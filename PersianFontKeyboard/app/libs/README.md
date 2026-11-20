# app/libs

Place Samsung's **S Pen Remote SDK** here (e.g. `spenremote-v1.0.0.aar`, downloadable from
https://developer.samsung.com/galaxy-spen-remote after accepting Samsung's license).

With the file present, the stylus system ("سامانه قلم نوری") enables Samsung Air Actions
(button click in the air + hold-and-swipe gestures). Without it the app builds and runs normally;
the info dialog just reports that the library is not included.

Use the Samsung SDK's own file as-is. The app talks to it by reflection, so no code change is needed.
