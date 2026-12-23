A=io.github.fuzzhawk.hexchords; D=$(adb shell pm list packages | grep -oE '[a-z.]*documentsui' | head -1); echo "PICKER $D"
cp .github/AppTest.tmp app/src/androidTest/java/io/github/fuzzhawk/hexchords/AppTest.kt
./gradlew -q :app:installDebug :app:installDebugAndroidTest
run() { adb shell am instrument -w -e class $A.AppTest#$1 $A.test/androidx.test.runner.AndroidJUnitRunner > out.txt; echo "TRY $2 $1 $(grep -E '^OK|Expected|On screen|Error|crashed' out.txt | tr -d '\r' | tr '\n' ' ')"; }
cold() { adb shell pm clear $D > /dev/null; adb shell am force-stop com.google.android.providers.media.module; }
for i in 1 2 3 4 5 6; do cold; run tempOldSelector cold$i; cold; run midiSavesThroughTheFilePicker cold$i; done
adb shell settings put global always_finish_activities 1
for i in 1 2 3; do run midiSavesThroughTheFilePicker finish$i; done
adb shell settings put global always_finish_activities 0
adb shell am instrument -w $A.test/androidx.test.runner.AndroidJUnitRunner | grep -vE '^\s+at '
