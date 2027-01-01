package com.chimezie.tidy.clean;

/** The few things Tidy asks Shizuku's side to do. Nothing else can be run through it. */
interface IHelper {
    /** Shizuku calls this by number when it's finished with the helper. */
    void destroy() = 16777114;
    /** Empties every app's cache. */
    boolean clearCaches() = 1;
    /** Lets [app] see how much room each app takes. */
    boolean allowSizes(String app, int user) = 2;
    /** Gets ready to clear chosen apps in Settings, on a screen nobody sees if [hidden]. Null when it worked, or what went wrong. */
    String open(boolean hidden) = 3;
    /** Clears the one app [id], whose page in Settings is headed [name]. Null when it worked, or what went wrong. */
    String clearOne(String id, String name) = 4;
    void close() = 5;
}
