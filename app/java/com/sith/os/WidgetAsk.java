package com.sith.os;

import android.app.Activity;
import android.app.Fragment;
import android.app.FragmentManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/** Gets one widget ready: Android's question whether Sith OS may show widgets, then the widget's own setup screen. Unseen; public because Android makes it again after a restart. */
@SuppressWarnings("deprecation")
public final class WidgetAsk extends Fragment {
    interface Done { void ready(int id); void failed(String why); }
    private static final int BIND = 1, SETUP = 2;
    private AppWidgetProviderInfo info; private Done done; private int id;

    static void start(Activity a, AppWidgetProviderInfo info, int size, Done done) {
        WidgetAsk f = new WidgetAsk(); f.info = info; f.done = done;
        try {
            FragmentManager m = a.getFragmentManager(); m.beginTransaction().add(f, "widget").commitAllowingStateLoss(); m.executePendingTransactions();
            f.id = new AppWidgetHost(a.getApplicationContext(), WidgetKit.HOST).allocateAppWidgetId();
            Bundle o = WidgetKit.options(88 * WidgetGrid.SIZES[size][0] - 8, 110 * WidgetGrid.SIZES[size][1] - 8); // close; the grid tells the exact size
            if (AppWidgetManager.getInstance(a).bindAppWidgetIdIfAllowed(f.id, info.getProfile(), info.provider, o)) { f.setup(); return; }
            f.startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, f.id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile())
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, o), BIND);
        } catch (RuntimeException e) { f.end("Android didn't allow this widget"); }
    }
    private void setup() {
        boolean optional = Build.VERSION.SDK_INT >= 28 && (info.widgetFeatures & 4) != 0 && (info.widgetFeatures & 1) != 0; // CONFIGURATION_OPTIONAL and RECONFIGURABLE
        if (info.configure == null || optional) { end(null); return; }
        try { startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).setComponent(info.configure).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id), SETUP); }
        catch (RuntimeException e) {
            // a setup screen only Android may open: it answers the activity, not us, so the widget is placed right away
            try { new AppWidgetHost(getActivity().getApplicationContext(), WidgetKit.HOST).startAppWidgetConfigureActivityForResult(getActivity(), id, 0, 78, null); } catch (RuntimeException ignored) {}
            end(null);
        }
    }
    @Override public void onActivityResult(int req, int res, Intent d) {
        if (info == null) return; // a new one after a restart; the next start sweeps its id
        if (res != Activity.RESULT_OK) end(""); else if (req == BIND) setup(); else end(null);
    }
    /** null is success, "" a change of mind. */
    private void end(String why) {
        Activity a = getActivity(); Done d = done; done = null; if (d == null) return;
        if (why != null && id != 0 && a != null) WidgetKit.forget(a, id);
        if (a != null) a.getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        if (why == null) d.ready(id); else d.failed(why);
    }
}
