#!/system/bin/sh
# KaiAssist, one-shot, read-only. Run from an already authorized ADB session.
# Only device-side filters can see raw settings. Print summaries, no raw dumps.
export LC_ALL=C
for bin in awk settings cmd am pidof dumpsys; do
    command -v "$bin" >/dev/null 2>&1 || { echo "ERROR Missing Android utility: $bin"; exit 2; }
done
kai=com.kaiserdev.geminitrigger
u=$(am get-current-user 2>/dev/null)
case "$u" in ''|*[!0-9]*) echo "ERROR Android user unavailable"; exit 2;; esac
version=$(dumpsys package "$kai" 2>/dev/null | awk '/^[ \t]*versionName=/{sub(/.*versionName=/,""); if ($1 ~ /^[a-zA-Z0-9._-]+$/) print $1; exit}')
if [ -z "$version" ]; then echo "ERROR KaiAssist not detected"; exit 2; fi
launcher=$(cmd package resolve-activity --brief --user "$u" -a android.intent.action.MAIN -c android.intent.category.HOME 2>/dev/null | tail -n 1 |cut -d/ -f1)
case "$launcher" in *[!a-zA-Z0-9._]*|'') launcher=__unknown__;; esac
duration=$1
case "$duration" in 10|15|30|45|60) ;; *) duration=45;; esac
clock_ms() {
    read -r up spare < /proc/uptime
    secpart=${up%.*}
    frac=${up#*.}
    echo $((secpart * 1000 + (1$frac - 100)*10))
}
owner() {
    dumpsys settings 2>/dev/null | awk -v user="$u" '
    BEGIN { list="unavailable"; flag="unavailable" }
    /SETTINGS \(user [0-9]+\)/ { ok=(index($0,"SECURE SETTINGS (user " user ")")>0); next }
    ok && $1 ~ /^_id:/ && ($2=="name:enabled_accessibility_services" || $2=="name:accessibility_enabled") {
        p=$3; if (p !~ /^pkg:[a-zA-Z0-9_.]+$/) next; sub(/^pkg:/,"",p);
        if ($2=="name:enabled_accessibility_services") list=p; else flag=p
    }
    END { print "list_pkg=" list " flag_pkg=" flag }'
}
foreground() {
    dumpsys activity activities 2>/dev/null | awk -v home="$launcher/" -v app="$kai/" -v user=" u$u " '
    /topResumedActivity=|mResumedActivity:|mResumedActivity=/ {
        if (!index($0,user)) next
        if (index($0,home)) print "HOME"
        else if (index($0,app)) print "KAI"
        else if (index($0,"com.android.settings/") || index($0,"com.vivo.settings/")) print "SETTINGS"
        else print "OTHER"
        found=1; exit
    }
    END{if (!found) print "unknown"}'
}
service() {
    dumpsys -t 2 activity service "$kai/.GeminiPowerService" 2>/dev/null | awk '
    BEGIN {state="not_confirmed"}
    /waitingForFirstUnlock=true/{state="waiting_unlock"}
    /masterEnabled=true/{state="connected"}
    /masterEnabled=false/{state="paused"}
    END {print "service=" state}'
}
echo "KaiAssist $version | accessibility test | $duration s | local only"
echo "device_time=$(date +%H:%M:%S) api=$(getprop ro.build.version.sdk)"
echo "t_ms = elapsed time, foreground = sampled activity, entries = enabled services count"
echo "list_pkg and flag_pkg = Android settings record packages, not necessarily initiators"
start=$(clock_ms)
old_core=; old_fg=; old_pid=; pid_tag=0; loops=0; maxdt=0; prev=$start
evidence() {
    local event_ms=$1 a b
    a=$(owner)
    b=$(service)
    echo "  for_ms=$event_ms read_ms=$(($(clock_ms)-start)) $a $b"
}
while :; do
    now=$(clock_ms)
    elapsed=$((now-start))
    if [ "$elapsed" -ge "$((duration*1000))" ] || [ "$loops" -ge 1200 ]; then break; fi
    gap=$((now-prev)); prev=$now
    if [ "$gap" -gt "$maxdt" ]; then maxdt=$gap; fi
    raw=$(settings --user "$u" get secure enabled_accessibility_services 2>/dev/null)
    rc=$?
    listed=no; n=0
    case "$raw" in
      null|'') if [ "$rc" != "0" ] || [ -z "$raw" ]; then listed=unknown; n=unknown; fi;;
      *) if [ "$rc" != 0 ] || [ "${#raw}" -gt 16384 ]; then listed=unknown; n=unknown
         else
            set -f
            saved=$IFS; IFS=:
            for part in $raw; do
                case "$part" in
                  "$kai/$kai.GeminiPowerService"|"$kai/.GeminiPowerService") listed=yes;;
                  */*) ;;
                  *) listed=unknown; n=unknown; break;;
                esac
                n=$((n+1))
            done
            IFS=$saved
         fi;;
    esac
    flag=$(settings --user "$u" get secure accessibility_enabled 2>/dev/null)
    case "$flag" in 0|1) ;;*) flag=unknown;;esac
    pid=$(pidof "$kai" 2>/dev/null)
    if [ -z "$pid" ]; then process=absent
    else
        if [ "$old_pid" != "$pid" ]; then pid_tag=$((pid_tag+1)); fi
        process="P$pid_tag"
    fi
    old_pid=$pid
    core="kai=$listed entries=$n global=$flag process=$process"
    fg=$(foreground)
    stamp=$(($(clock_ms)-start))
    if [ "$core" != "$old_core" ] || [ "$fg" != "$old_fg" ] || [ "$loops" -eq 0 ]; then
        echo "t_ms=$elapsed..$stamp foreground=$fg $core"
        if [ "$core" != "$old_core" ]; then
            evidence "$elapsed" </dev/null &
        fi
        old_core=$core; old_fg=$fg
    fi
    loops=$((loops+1))
    sleep 0.05
done
wait
echo "end t_ms=$(($(clock_ms)-start)) samples=$loops max_gap_ms=$maxdt $(owner) $(service)"
