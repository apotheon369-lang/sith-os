package com.sith.os;

/** A view that does work only while seen. The launcher calls these; never start timers or listeners before onShow. */
interface Live {
    void onShow();
    void onHide();
    /** Installed apps or their icons changed. */
    void onApps();
}
