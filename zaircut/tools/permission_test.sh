#!/usr/bin/env bash
# Prueba de permisos denegados en el emulador: instala la app sin conceder permisos y ejecuta PermissionTest.
# Uso (desde zaircut/, con un emulador conectado y las APK debug ya compiladas): tools/permission_test.sh
set -u
APK=app/build/outputs/apk/debug/app-debug.apk
TAPK=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
timeout 120 adb uninstall com.zairvek.zaircut.test >/dev/null 2>&1 || true
timeout 120 adb uninstall com.zairvek.zaircut >/dev/null 2>&1 || true
if ! timeout 180 adb install -r -t "$APK" || ! timeout 180 adb install -r -t "$TAPK"; then echo "PERMISOS_FALLO no se pudo instalar"; exit 1; fi
timeout 120 adb shell pm revoke com.zairvek.zaircut android.permission.CAMERA 2>/dev/null || true
timeout 120 adb shell pm revoke com.zairvek.zaircut android.permission.RECORD_AUDIO 2>/dev/null || true
out=$(timeout 240 adb shell am instrument -w -e expectDenied 1 -e class com.zairvek.zaircut.PermissionTest com.zairvek.zaircut.test/androidx.test.runner.AndroidJUnitRunner 2>&1)
echo "$out" | tail -40
if echo "$out" | grep -q "OK (1 test)"; then echo "PERMISOS_OK"; else echo "PERMISOS_FALLO"; exit 1; fi
