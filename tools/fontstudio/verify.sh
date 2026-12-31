#!/bin/bash
set -e
d=$(mktemp -d)
javac -encoding utf-8 -nowarn -d "$d" PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/tvradio/TvRadioPackage.java tools/fontstudio/VerifyFontStudio.java
java -cp "$d" VerifyFontStudio "$1"
