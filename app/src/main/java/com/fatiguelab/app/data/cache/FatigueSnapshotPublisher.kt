package com.fatiguelab.app.data.cache

import com.fatiguelab.app.domain.engine.FatigueSnapshot

/**
 * Yorgunluk yeniden hesaplandığında hafif widget özetini yayınlayan soyutlama.
 *
 * Üretimde [com.fatiguelab.app.widget.WidgetFatigueSnapshotPublisher] küçük JSON
 * dosyasını yazar ve `FatigueWidget().updateAll(context)` çağırır. Testlerde
 * sahte uygulamalar enjekte edilebilir.
 */
fun interface FatigueSnapshotPublisher {
    suspend fun publish(snapshot: FatigueSnapshot, savedAtEpochMillis: Long)
}
