package com.fatiguelab.app.data

import com.fatiguelab.app.data.local.FatigueLabDatabase
import com.fatiguelab.app.domain.navigation.ModuleRecordFlags

/**
 * Aşama 7 modüllerinin (`Yarışlar & Müsabakalar`, `HIIT`) otomatik görünürlüğü
 * için gerçek Room kayıt sayılarına bakar.
 *
 * Aşama 5'teki geçici oturum-metni sezgisi kaldırıldı: güç oturumlarının
 * etiket/not içeriği bu modülleri artık etkilemez.
 */
suspend fun loadModuleRecordFlags(database: FatigueLabDatabase): ModuleRecordFlags =
    ModuleRecordFlags(
        hasRaces = database.raceRecordDao().count() > 0,
        hasHiit = database.hiitSessionDao().count() > 0,
    )
