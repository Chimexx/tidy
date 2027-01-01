package com.chimezie.tidy.clean;

/** The few things Tidy asks Shizuku's side to do. Nothing else can be run through it. */
interface IHelper {
    /** Shizuku calls this by number when it's finished with the helper. */
    void destroy() = 16777114;
    /** Empties every app's cache. */
    boolean clearCaches() = 1;
    /** Lets [app] see how much room each app takes. */
    boolean allowSizes(String app, int user) = 2;
    /** Turns on one of Tidy's own services that can tap, beside any that are on already. */
    boolean allowTaps(String service, int user) = 3;
}
