package com.lokey0905.FitnessHooks

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.UserManager
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class HealthConnectSteps {
    enum class Availability {
        AVAILABLE, INSTALL_REQUIRED, UPDATE_REQUIRED, WORK_PROFILE_UNSUPPORTED, PROFILE_UNSUPPORTED, UNAVAILABLE
    }

    enum class Result {
        READY, PERMISSION_REQUIRED, SYNCED, CLEARED, HOUR_CHANGED, UNAVAILABLE, FAILED
    }

    fun interface Callback {
        fun onResult(result: Result)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun checkPermission(context: Context, callback: Callback) {
        runWithPermission(context, callback) { Result.READY }
    }

    fun sync(context: Context, count: Int, expectedHourStartSeconds: Long, callback: Callback) {
        val appContext = context.applicationContext
        runWithPermission(appContext, callback) { client ->
            if (count !in 0..HealthConnectStepPlan.MAX_COUNT) {
                return@runWithPermission Result.FAILED
            }

            // Finish an accepted write before another Activity instance can mutate the same record.
            withContext(NonCancellable) {
                val now = Instant.now()
                val zone = ZoneId.systemDefault()
                if (HealthConnectStepPlan.currentHourStartSeconds(now, zone) != expectedHourStartSeconds) {
                    return@withContext Result.HOUR_CHANGED
                }
                if (!now.isAfter(Instant.ofEpochSecond(expectedHourStartSeconds))) {
                    return@withContext Result.FAILED
                }

                if (count == 0) {
                    val interval = HealthConnectStepPlan.interval(now, zone, expectedHourStartSeconds)
                    client.deleteRecords(
                        StepsRecord::class,
                        TimeRangeFilter.between(interval.start, interval.end),
                    )
                    return@withContext if (persistTotal(appContext, count, expectedHourStartSeconds)) {
                        Result.CLEARED
                    } else Result.FAILED
                }

                writeHour(client, appContext, count, expectedHourStartSeconds)
            }
        }
    }

    /**
     * Adds walked steps to this app's total for the current hour. A new hour starts from zero, so
     * the walk and the Steps page always share one record per hour instead of overlapping ones.
     */
    fun addSteps(context: Context, steps: Int, callback: Callback) {
        val appContext = context.applicationContext
        runWithPermission(appContext, callback) { client ->
            if (steps <= 0) {
                return@runWithPermission Result.FAILED
            }
            withContext(NonCancellable) {
                val now = Instant.now()
                val hour = HealthConnectStepPlan.currentHourStartSeconds(now, ZoneId.systemDefault())
                if (!now.isAfter(Instant.ofEpochSecond(hour))) {
                    return@withContext Result.FAILED
                }
                val totals = appContext.getSharedPreferences(HookConfig.PREFS_NAME, Context.MODE_PRIVATE)
                val base = if (totals.getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1) == hour) {
                    totals.getInt(HookConfig.KEY_HEALTH_STEP_COUNT, 0)
                } else 0
                val total = minOf(base.toLong() + steps, HealthConnectStepPlan.MAX_COUNT.toLong()).toInt()
                writeHour(client, appContext, total, hour)
            }
        }
    }

    /** Replaces this app's record for the hour with the total; the caller holds the operation lock. */
    private suspend fun writeHour(
        client: HealthConnectClient,
        appContext: Context,
        count: Int,
        expectedHourStartSeconds: Long,
    ): Result {
        val preferences = appContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val revision = HealthConnectStepPlan.nextRevision(
            preferences.getLong(REVISION_KEY, 0),
            Instant.now().toEpochMilli(),
        )
        if (!preferences.edit().putLong(REVISION_KEY, revision).commit()) {
            return Result.FAILED
        }

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        if (HealthConnectStepPlan.currentHourStartSeconds(now, zone) != expectedHourStartSeconds) {
            return Result.HOUR_CHANGED
        }
        val interval = HealthConnectStepPlan.interval(now, zone, expectedHourStartSeconds)
        val record = StepsRecord(
            startTime = interval.start,
            startZoneOffset = interval.startOffset,
            endTime = interval.end,
            endZoneOffset = interval.endOffset,
            count = count.toLong(),
            metadata = Metadata.manualEntry(interval.clientRecordId, revision),
        )
        client.insertRecords(listOf(record))
        return if (persistTotal(appContext, count, expectedHourStartSeconds)) Result.SYNCED else Result.FAILED
    }

    private fun runWithPermission(
        context: Context,
        callback: Callback,
        operation: suspend (HealthConnectClient) -> Result,
    ) {
        val appContext = context.applicationContext
        scope.launch {
            val result = try {
                operationMutex.withLock {
                    withContext(Dispatchers.IO) {
                        if (availability(appContext) != Availability.AVAILABLE) {
                            return@withContext Result.UNAVAILABLE
                        }
                        val client = createClient(appContext)
                        if (!client.permissionController.getGrantedPermissions().containsAll(writePermissions())) {
                            return@withContext Result.PERMISSION_REQUIRED
                        }
                        coroutineContext.ensureActive()
                        operation(client)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SecurityException) {
                Result.PERMISSION_REQUIRED
            } catch (_: Exception) {
                Result.FAILED
            }
            coroutineContext.ensureActive()
            callback.onResult(result)
        }
    }

    fun close() {
        scope.cancel()
    }

    private fun persistTotal(context: Context, count: Int, hour: Long): Boolean =
        context.getSharedPreferences(HookConfig.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, count)
            .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, hour)
            .commit()

    companion object {
        const val PROVIDER_PACKAGE = "com.google.android.apps.healthdata"
        private const val PREFERENCES = "health_connect_steps"
        private const val REVISION_KEY = "last_record_revision"
        private val operationMutex = Mutex()

        @JvmStatic
        fun currentHourStartSeconds(): Long =
            HealthConnectStepPlan.currentHourStartSeconds(Instant.now(), ZoneId.systemDefault())

        @JvmStatic
        fun availability(context: Context): Availability {
            return try {
                val sdkStatus = sdkStatus(context)
                val userManager = context.getSystemService(UserManager::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && userManager?.isManagedProfile == true) {
                    return Availability.WORK_PROFILE_UNSUPPORTED
                }
                // OEM clone spaces are not necessarily managed work profiles. Let the SDK decide.
                when (sdkStatus) {
                    HealthConnectClient.SDK_AVAILABLE -> Availability.AVAILABLE
                    HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                            && !StandaloneHealthConnect.isModuleSelected(context)
                        ) {
                            Availability.UNAVAILABLE
                        } else {
                            try {
                                context.packageManager.getApplicationInfo(PROVIDER_PACKAGE, 0)
                                Availability.UPDATE_REQUIRED
                            } catch (_: PackageManager.NameNotFoundException) {
                                Availability.INSTALL_REQUIRED
                            }
                        }
                    }
                    else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && userManager?.isProfile == true
                    ) Availability.PROFILE_UNSUPPORTED else Availability.UNAVAILABLE
                }
            } catch (_: RuntimeException) {
                Availability.UNAVAILABLE
            }
        }

        @JvmStatic
        fun sdkStatus(context: Context): Int =
            if (StandaloneHealthConnect.isModuleSelected(context)) {
                StandaloneHealthConnect.sdkStatus(context)
            } else {
                HealthConnectClient.getSdkStatus(context)
            }

        @JvmStatic
        fun createClient(context: Context): HealthConnectClient =
            if (StandaloneHealthConnect.isModuleSelected(context)) {
                // Never fall back to a different data store after the user selects the APK.
                StandaloneHealthConnect.createClient(context, HealthConnectSteps::class.java.classLoader)
                    as HealthConnectClient
            } else {
                HealthConnectClient.getOrCreate(context)
            }

        private val appPermissionContract: ActivityResultContract<Set<String>, Set<String>> by lazy {
            try {
                @Suppress("UNCHECKED_CAST")
                val contract = Class.forName(
                    "androidx.health.connect.client.permission.HealthPermissionsRequestAppContract",
                    true,
                    HealthConnectSteps::class.java.classLoader,
                ).getDeclaredConstructor(String::class.java).newInstance(PROVIDER_PACKAGE)
                    as ActivityResultContract<Set<String>, Set<String>>
                contract
            } catch (failure: ReflectiveOperationException) {
                throw IllegalStateException("Standalone Health Connect permission contract unavailable", failure)
            }
        }

        @JvmStatic
        fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
            object : ActivityResultContract<Set<String>, Set<String>>() {
                private val defaultContract = PermissionController.createRequestPermissionResultContract()

                // The selected provider can change after ActivityResult registration.
                private fun currentContract(context: Context) =
                    if (StandaloneHealthConnect.isModuleSelected(context)) appPermissionContract
                    else defaultContract

                override fun createIntent(context: Context, input: Set<String>): Intent =
                    currentContract(context).createIntent(context, input)

                override fun getSynchronousResult(context: Context, input: Set<String>) =
                    currentContract(context).getSynchronousResult(context, input)

                override fun parseResult(resultCode: Int, intent: Intent?): Set<String> =
                    if (intent?.hasExtra("granted_permissions_string") == true) {
                        // Inspect the response format so a recreated Activity parses an in-flight
                        // APK request correctly even if its provider setting has since changed.
                        appPermissionContract.parseResult(resultCode, intent)
                    } else {
                        defaultContract.parseResult(resultCode, intent)
                    }
            }

        @JvmStatic
        fun writePermissions(): Set<String> = setOf(HealthPermission.getWritePermission(StepsRecord::class))

        @JvmStatic
        fun settingsIntent(context: Context): Intent {
            if (StandaloneHealthConnect.isModuleSelected(context)) {
                return StandaloneHealthConnect.settingsIntent(context)
            }
            val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                intent.setPackage(PROVIDER_PACKAGE)
            }
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return intent
        }
    }
}
