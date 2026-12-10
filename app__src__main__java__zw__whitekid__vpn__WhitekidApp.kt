package zw.whitekid.vpn

import android.app.Application
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Store

class WhitekidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        AppLog.init(this)
        // write any crash to the connection log first, so the next run (and Connection logs) can show what happened
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { AppLog.log("CRASH in ${t.name}: ${e.javaClass.simpleName}: ${e.message}") }
            prev?.uncaughtException(t, e)
        }
    }
}
