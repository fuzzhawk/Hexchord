A=io.github.fuzzhawk.hexchords
./gradlew -q :app:installDebug :app:installDebugAndroidTest
for i in 1 2 3 4 5; do adb shell pm clear com.google.android.documentsui >/dev/null
echo "TRY $i"; adb shell am instrument -w $A.test/androidx.test.runner.AndroidJUnitRunner | grep -vE '^\s+at (org.junit|androidx|java|android)' | cut -c1-400 | sed 's/^/OUT:/'; done
