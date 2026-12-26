package com.lee.rokidos;
/** Fail closed when stock user-visible notification consent/conditions are absent. */
final class StockNoticePolicy {
    static boolean mayPost(boolean enabled,boolean notifications,boolean channelEnabled,boolean unlocked,boolean interactive){
        return enabled&&notifications&&channelEnabled&&unlocked&&interactive;
    }
}
