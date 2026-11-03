package net.iegy.cassette

import android.app.Application
import net.iegy.cassette.core.Prefs

class CassetteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        net.iegy.cassette.core.Crash.install(this)
        Prefs.init(this)
        net.iegy.cassette.core.Mixtapes.init(this)
        net.iegy.cassette.core.Stats.init(this)
    }

    companion object {
        lateinit var instance: CassetteApp
            private set
    }
}
