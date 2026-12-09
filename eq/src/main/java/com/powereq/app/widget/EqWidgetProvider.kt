package com.powereq.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.powereq.app.MainActivity
import com.powereq.app.R
import com.powereq.app.data.EqStore
import com.powereq.app.service.EqService

/** Home-screen widget: preset name, on/off and next preset. */
class EqWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        EqStore.init(context)
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    companion object {
        fun views(ctx: Context): RemoteViews {
            val s = EqStore.settings.value
            val v = RemoteViews(ctx.packageName, R.layout.widget_eq)
            v.setTextViewText(R.id.widget_title, s.current.name)
            v.setTextViewText(R.id.widget_state, if (s.enabled) ctx.getString(R.string.state_on) else ctx.getString(R.string.state_off))
            v.setTextViewText(R.id.widget_toggle, if (s.enabled) ctx.getString(R.string.turn_off) else ctx.getString(R.string.turn_on))
            fun svc(action: String, code: Int) = PendingIntent.getForegroundService(
                ctx, 100 + code, Intent(ctx, EqService::class.java).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(R.id.widget_toggle, svc(EqService.ACTION_TOGGLE, 1))
            v.setOnClickPendingIntent(R.id.widget_next, svc(EqService.ACTION_NEXT, 2))
            v.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            return v
        }

        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, EqWidgetProvider::class.java))
            if (ids.isNotEmpty()) m.updateAppWidget(ids, views(ctx))
        }
    }
}
