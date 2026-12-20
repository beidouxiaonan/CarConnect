package com.shilapi.xcertplay.patch;

/** Only a foreground confirmation can request one indexed disconnect after a local restart. */
final class RestartPermit {
    static final long TTL=120000L, MAX_COOLDOWN=45000L;
    static final RestartPermit NONE=new RestartPermit(false,0);
    final boolean passive;
    final long delayMs;
    final boolean once;
    static final long CONSENT_MS=60000L;
    private RestartPermit(long delay){passive=true;delayMs=delay;once=true;}
    // A missing or expired opt-in, changed process context or any changed preference falls back to read-only.
    RestartPermit confirmed(boolean requested,boolean newProcess,boolean samePhone,boolean options,
            long elapsedAge,long wallAge){
        if(!passive||!requested||!newProcess||!samePhone||!options||elapsedAge<0||elapsedAge>=CONSENT_MS
            ||wallAge<0||wallAge>=CONSENT_MS||Math.abs(elapsedAge-wallAge)>3000L)return this;
        return new RestartPermit(delayMs);
    }
    private RestartPermit(boolean value,long delay){passive=value;delayMs=delay;once=false;}
    // stopSession(false retry) can legitimately call stopSelf once the old worker is gone.
    // A replacement or a newly started controller is never part of the previous operation.
    static boolean previousServiceOnly(Object initial,Object live,boolean stopping,boolean destroyed){
        return initial==live||(stopping&&initial!=null&&live==null&&destroyed);
    }
    static RestartPermit read(long issued,long remaining,long now){
        if(issued<0||now<issued||now-issued>=TTL)return NONE;
        // A wall clock adjustment must never shorten a pending VF cooldown.
        long bounded=Math.min(MAX_COOLDOWN,Math.max(0,remaining));
        return new RestartPermit(true,Math.max(0,bounded-(now-issued)));
    }
}
