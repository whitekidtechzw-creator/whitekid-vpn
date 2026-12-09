package zw.whitekid.vpn

import android.app.Application
import zw.whitekid.vpn.data.AppLog
import zw.whitekid.vpn.data.Store

class WhitekidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        AppLog.init(this)
    }
}
