#!/system/bin/sh
# Once, on the first start: turns off the phone apps that live outside our
# partition. Nothing is erased, and what the person turns back on stays on.
# The launcher's own permissions too: default-permissions.xml only counts on the
# very first start of Android, which may have come before Valhalla.
if [ "$(settings get global valhalla_permissoes)" != 1 ]; then
    for name in ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION BLUETOOTH_CONNECT BLUETOOTH_SCAN POST_NOTIFICATIONS; do
        pm grant org.valhallaos.launcher android.permission.$name
    done
    settings put global valhalla_permissoes 1
fi
[ "$(settings get global valhalla_enxuto)" = 1 ] && exit 0
for app in com.android.mms.service com.android.simappdialog com.android.smspush com.android.calllogbackup \
    com.android.printspooler com.android.bips com.android.printservice.recommendation \
    com.android.wallpaper.livepicker com.android.wallpaperbackup com.android.dreams.basic com.android.dreams.phototable \
    org.lineageos.etar org.lineageos.recorder org.lineageos.audiofx; do
    [ -n "$(pm path $app)" ] && pm disable-user --user 0 $app
done
settings put global valhalla_enxuto 1
