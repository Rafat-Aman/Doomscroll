# Proguard rules for doomscroll application
# Add project specific Proguard rules here.
# By default, the optimization rules are applied.

-keep class com.doomscroll.counter.service.ScrollAccessibilityService { *; }
-keep class com.doomscroll.counter.service.ScrollCounterService { *; }
-keep class com.doomscroll.counter.data.ScrollRepository { *; }
