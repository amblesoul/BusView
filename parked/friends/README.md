# Friends (parked)

Location sharing between paired friends — complete and tested, but **parked** because Google Play Protect
flags a sideloaded build that has background location + a foreground location service + self-install as
"harmful", which would scare people away from installing BusView.

To bring it back: move these files back into `app/src/com/infobus/live/` (and `FriendList.java` into `logic/`),
restore the manifest entries (`ACCESS_BACKGROUND_LOCATION`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`,
the `ShareService` declaration with `foregroundServiceType="location"`), and the Friends chip/screen/banner in
`MainActivity` — all of it is in git history (branch `park-friends`, commit "Park Friends").
The relay (`/f/*` on the Worker, D1 tables) stays deployed and is independent of the app.
Preferably ship it through Google Play, where Play Protect trusts the installer.
