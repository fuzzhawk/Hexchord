pip install -q pillow --break-system-packages
shot() { adb exec-out screencap -p > s.png; python3 -c "
from PIL import Image; Image.open('s.png').convert('RGB').resize((432,960)).save('s.jpg',quality=60)"; echo "SHOT-$1"; base64 -w 400 s.jpg | sed 's/^/B64:/'; echo "END-$1"; }
A=io.github.fuzzhawk.hexchords
./gradlew -q :app:installDebug :app:installDebugAndroidTest
adb shell am start -W -n $A/.MainActivity; sleep 6; shot main
for i in 1 2 3 4 5 6 7 8; do
  adb logcat -c
  adb shell am instrument -w -e class $A.AppTest#midiSavesThroughTheFilePicker $A.test/androidx.test.runner.AndroidJUnitRunner > out.txt
  echo "TRY $i"; grep -E 'OK|Expected|On screen|Error' out.txt
  if ! grep -q '^OK' out.txt; then adb logcat -d | grep -iE 'documentsui|hexchords|chromium|ActivityTaskManager' | tail -40 | sed 's/^/LOG:/'; fi
done
adb shell am instrument -w $A.test/androidx.test.runner.AndroidJUnitRunner | grep -vE '^\s+at '
