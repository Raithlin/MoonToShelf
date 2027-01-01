package za.co.raithlin.moontoshelf

import android.app.Application

class MoonToShelfApplication : Application() {
    lateinit var repository: ReadingRepository
        private set
    lateinit var settings: SettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        // Only our abandoned inspection copies: never sweep unrelated cache or user storage.
        cacheDir.listFiles()?.filter { it.isFile && it.name.startsWith("epub-inspect-") }
            ?.forEach { it.delete() }
        repository = ReadingRepository(this)
        settings = SettingsStore(this)
    }
}
