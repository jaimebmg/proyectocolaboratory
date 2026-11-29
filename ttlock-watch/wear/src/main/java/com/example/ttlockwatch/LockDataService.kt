package com.example.ttlockwatch

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/** Recibe el lockData que el móvil envía al pulsar "Guardar" y lo guarda en el reloj. */
class LockDataService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        for (e in events) {
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == "/lock") {
                val lockData = DataMapItem.fromDataItem(e.dataItem).dataMap.getString("lockData").orEmpty()
                DirectLock.save(this, lockData)
            }
        }
    }
}
