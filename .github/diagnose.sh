A=io.github.fuzzhawk.hexchords; D=com.google.android.documentsui
./gradlew -q :app:installDebug :app:installDebugAndroidTest
run() { adb logcat -c; adb shell am instrument -w -e class $A.AppTest#midiSavesThroughTheFilePicker $A.test/androidx.test.runner.AndroidJUnitRunner > out.txt; echo "TRY $1"; grep -vE '^\s+at (org.junit|androidx|java|android)' out.txt | cut -c1-300 | head -12 | sed 's/^/OUT:/'; adb logcat -d | grep -E "AndroidRuntime|System.err|START u0|Toast|avc.*(find|md5)" | cut -c1-260 | tail -15 | sed 's/^/LOG:/'; }
run plain
adb shell 'ls -la /sdcard/ /sdcard/Download /sdcard/Documents; md5sum /sdcard/*/*.mid; id' | sed 's/^/LS:/'
adb shell "find /sdcard/ -name '*.mid' -exec md5sum {} \;" 2>&1 | sed 's/^/FIND:/'
adb shell settings put global always_finish_activities 1
run finish
adb shell 'md5sum /sdcard/*/*.mid; ls -la /sdcard/*/*.mid' | sed 's/^/LS2:/'
