package com.skyplus.billdesk.printing.escpos

import android.content.Context
import android.util.Base64
import com.skyplus.billdesk.domain.kot.KotSlip
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID

/** UI-facing status deliberately does not claim that paper physically printed. */
enum class EscPosDispatchState { QUEUED, SENDING, SENT_TO_PRINTER, PRINT_FAILED }

data class EscPosDispatchStatus(
    val jobId: String,
    val stationId: String,
    val stationName: String,
    val state: EscPosDispatchState,
    val message: String,
    val updatedAtEpochMillis: Long
)

private data class PrintJob(val id: String, val stationId: String, val stationName: String, val bytes: ByteArray)

/**
 * KOT dispatch + retry queue. Failed jobs are durably retained in app-private
 * preferences; a successful socket write means only "sent to printer", never
 * physical print confirmation (Bluetooth SPP is write-only).
 */
class KotEscPosDispatcher(
    context: Context,
    private val transportForStation: (stationId: String) -> EscPosTransport?,
    private val encoder: EscPosKotEncoder = EscPosKotEncoder(),
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private val preferences = context.applicationContext.getSharedPreferences("escpos_retry_queue", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val mutableStatuses = MutableStateFlow<List<EscPosDispatchStatus>>(emptyList())
    val statuses: StateFlow<List<EscPosDispatchStatus>> = mutableStatuses.asStateFlow()

    init { restoreQueuedStatuses() }

    suspend fun dispatch(slips: List<KotSlip>): List<EscPosDispatchStatus> = mutex.withLock {
        slips.map { slip ->
            val job = PrintJob(UUID.randomUUID().toString(), slip.stationId, slip.stationName, encoder.encode(slip))
            val transport = transportForStation(slip.stationId)
            if (transport == null) {
                saveFailure(job, "அச்சு தோல்வி: நிலையத்திற்கு printer அமைக்கப்படவில்லை")
            } else {
                update(job, EscPosDispatchState.SENDING, "அச்சுப்பொறிக்கு அனுப்புகிறது…")
                try {
                    transport.send(job.bytes)
                    removeQueued(job.id)
                    update(job, EscPosDispatchState.SENT_TO_PRINTER,
                        "அச்சுப்பொறிக்கு அனுப்பப்பட்டது; physical print உறுதிப்படுத்தப்படவில்லை (${transport.displayName})")
                } catch (failure: Exception) {
                    saveFailure(job, "அச்சு தோல்வி: ${failure.message ?: failure.javaClass.simpleName}")
                }
            }
            mutableStatuses.value.first { it.jobId == job.id }
        }
    }

    suspend fun retry(jobId: String): EscPosDispatchStatus? = mutex.withLock {
        val job = loadQueue().firstOrNull { it.id == jobId } ?: return@withLock null
        val transport = transportForStation(job.stationId)
        if (transport == null) return@withLock saveFailure(job, "அச்சு தோல்வி: நிலையத்திற்கு printer அமைக்கப்படவில்லை")
        update(job, EscPosDispatchState.SENDING, "மீண்டும் அனுப்புகிறது…")
        try {
            transport.send(job.bytes)
            removeQueued(job.id)
            update(job, EscPosDispatchState.SENT_TO_PRINTER,
                "அச்ச��ப்பொறிக்கு அனுப்பப்பட்டது; physical print உறுதிப்படுத்தப்படவில்லை (${transport.displayName})")
        } catch (failure: Exception) {
            saveFailure(job, "அச்சு தோல்வி: ${failure.message ?: failure.javaClass.simpleName}")
        }
    }

    suspend fun retryAll(): List<EscPosDispatchStatus> = mutex.withLock {
        val jobs = loadQueue()
        jobs.map { job ->
            val transport = transportForStation(job.stationId)
            if (transport == null) saveFailure(job, "அச்சு தோல்வி: நிலையத்திற்கு printer அமைக்கப்படவில்லை")
            else {
                update(job, EscPosDispatchState.SENDING, "மீண்டும் அனுப்புகிறது…")
                try {
                    transport.send(job.bytes)
                    removeQueued(job.id)
                    update(job, EscPosDispatchState.SENT_TO_PRINTER,
                        "அச்சுப்பொறிக்கு அனுப்பப்பட்டது; physical print உறுதிப்படுத்தப்படவில்லை (${transport.displayName})")
                } catch (failure: Exception) {
                    saveFailure(job, "அச்சு தோல்வி: ${failure.message ?: failure.javaClass.simpleName}")
                }
            }
            mutableStatuses.value.first { it.jobId == job.id }
        }
    }

    private fun saveFailure(job: PrintJob, message: String): EscPosDispatchStatus {
        val jobs = loadQueue().filterNot { it.id == job.id } + job
        persistQueue(jobs)
        return update(job, EscPosDispatchState.PRINT_FAILED, message)
    }

    private fun update(job: PrintJob, state: EscPosDispatchState, message: String): EscPosDispatchStatus {
        val status = EscPosDispatchStatus(job.id, job.stationId, job.stationName, state, message, nowMillis())
        mutableStatuses.value = (mutableStatuses.value.filterNot { it.jobId == job.id } + status)
        return status
    }

    private fun loadQueue(): List<PrintJob> = try {
        val array = JSONArray(preferences.getString(KEY_QUEUE, "[]"))
        (0 until array.length()).map { index ->
            val row = array.getJSONObject(index)
            PrintJob(row.getString("id"), row.getString("stationId"), row.getString("stationName"),
                Base64.decode(row.getString("bytes"), Base64.NO_WRAP))
        }
    } catch (_: Exception) { emptyList() }

    private fun persistQueue(jobs: List<PrintJob>) {
        val array = JSONArray()
        jobs.forEach { job ->
            array.put(JSONObject().put("id", job.id).put("stationId", job.stationId)
                .put("stationName", job.stationName).put("bytes", Base64.encodeToString(job.bytes, Base64.NO_WRAP)))
        }
        check(preferences.edit().putString(KEY_QUEUE, array.toString()).commit()) { "Could not persist print retry queue" }
    }

    private fun removeQueued(jobId: String) = persistQueue(loadQueue().filterNot { it.id == jobId })

    private fun restoreQueuedStatuses() {
        mutableStatuses.value = loadQueue().map { job ->
            EscPosDispatchStatus(job.id, job.stationId, job.stationName, EscPosDispatchState.PRINT_FAILED,
                "அச்சு தோல்வி: காத்திருக்கும் print queue-ல் உள்ளது", nowMillis())
        }
    }

    companion object { private const val KEY_QUEUE = "queued_jobs" }
}
