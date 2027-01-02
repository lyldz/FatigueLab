package com.fatiguelab.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.fatiguelab.app.data.cache.FatigueSnapshotPublisher
import com.fatiguelab.app.data.cache.FatigueSnapshotStore
import com.fatiguelab.app.domain.engine.FatigueSnapshot
import kotlinx.coroutines.CancellationException

/**
 * Yorgunluk anlık görüntüsünü widget dosyasına yazar ve tüm widget'ları
 * yeniler. Hata durumunda ana senkronizasyon/yorgunluk akışını **asla**
 * düşürmez; yalnızca widget güncellemesi sessizce atlanır.
 */
class WidgetFatigueSnapshotPublisher(
    private val store: FatigueSnapshotStore,
    private val updateWidget: suspend () -> Unit,
) : FatigueSnapshotPublisher {

    constructor(context: Context) : this(
        store = FatigueSnapshotStore(context),
        updateWidget = { FatigueWidget().updateAll(context) },
    )

    override suspend fun publish(snapshot: FatigueSnapshot, savedAtEpochMillis: Long) {
        runCatching { store.save(snapshot, savedAtEpochMillis) }
        try {
            updateWidget()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Widget güncellemesi başarısız olsa bile ana akış devam eder.
        }
    }
}
