# Two-phone field sheet

Keep this sheet separate from the phones so you can leave both apps open. Use only test names and text. Leave names, codes and message contents off the sheet. Stay in a safe place where wireless use is allowed.

## Before moving apart

- [ ] Both devices have Bluetooth on, Wi-Fi off and cellular data off. If using airplane mode, re-enable Bluetooth.
- [ ] Pick fresh names and a room code. Reverse the name order on phone 2. Allow Bluetooth and keep the apps in the foreground.
- [ ] Start one metre apart. In Presence, each phone takes a turn announcing, going quiet and listening. Expect a delay of around two seconds after the last detection.
- [ ] Try Count B, three short bursts. Wait for eight seconds of silence and check the reading. Repeat with Checked and Words. Select the same code on both screens.
- [ ] For Notes, update both phones to 0.2. Choose Host and 15 seconds on one iPhone. Join on the other phone. Compare the timer and the second number in person. Never approve a mismatch.
- [ ] Send a harmless short note in each direction. Check the receipt and wait for the note to clear. Try a 161-byte paste. The previous draft should remain unchanged and sending should be blocked until review or correction.

## Check the countdown and taps

- [ ] With device haptics enabled, send “OK” twice about three seconds apart, waiting for the first receipt. The recipient should feel two light taps. Both copies should appear with separate countdowns. Check that the first clears about three seconds before the second.
- [ ] Mute the recipient using **Taps on**. Send another message. Look for **New** and check that it arrives without a tap. Reply in the other direction and check that the other phone still taps. Neither phone should beep.
- [ ] End and start a new room with 35 seconds. Check both timers before confirming. After 16 seconds the first message should still be visible. Wait for 35 seconds after arrival and check that it disappears.
- [ ] Near the five-minute limit, check that sending stops when a full timer no longer fits. Leave a harmless unsent draft and confirm that setup returns with no text when time runs out.

## Test real message delivery

After verifying together, move to the test distance. Open **Delivery check** in Notes on both phones. Reset both counters, then send **OK** five times from phone 1. Wait for the receipt or a delivery-unknown status each time. Send five from phone 2 the same way. Use the receiver’s count and the sender’s confirmed count for each direction. All notes count, including replies. There is no automatic test traffic.

| Path | 1 → 2 received / 5 | 1 → 2 confirmed / 5 | 2 → 1 received / 5 | 2 → 1 confirmed / 5 |
| --- | --- | --- | --- | --- |
| 1 m | | | | |
| 10 m | | | | |
| 30 m | | | | |
| 50 m | | | | |
| 100 m | | | | |
| One wall, note spacing | | | | |

Record results at each stop. If the link breaks, mark the run incomplete. A five-minute limit or an interruption clears the counts. Go back into close range to verify before the next trial. A receipt delay includes scheduling and retries. It cannot identify the distance or a particular room.

## Separately measure the timing channel

Choose **Range** on both devices. Reset only the listener's count before each run. Tap **Send 10 bursts** on the sender. Wait 50 seconds. Record the observed and readable counts before switching roles. Check orientation, height, pockets, walls and line of sight. A five-minute trial has room for only a few runs. Start new trials as needed.

| Path | 1 → 2 detected / 10 | 1 → 2 readable / 10 | 2 → 1 detected / 10 | 2 → 1 readable / 10 |
| --- | --- | --- | --- | --- |
| 1 m, same room | | | | |
| 10 m, clear path | | | | |
| 10 m, one wall | | | | |
| 30 m, clear path | | | | |
| 50 m, clear path | | | | |
| 100 m, clear path if safe | | | | |

A readable burst spans 0.5 to 2.5 seconds from first to last report. One detection can show presence while telling you little about the actual on-time. A count over ten indicates splitting or extra signals. Reset and repeat. Try three runs at a distance before drawing conclusions. The phone has no knowledge of distance.

## Check cleanup

- [ ] End on either phone during a note, then check the other phone's state. A disconnection can take time to reach the far end. End there too.
- [ ] Try a new session and lock a screen. Returning should show setup and empty fields.
- [ ] Try leaving the app during a burst. No trial should resume automatically.
- [ ] Test mismatched room codes, disabled Bluetooth and a 90-second verification timeout. No private note should be displayed.
- [ ] Try the same sample in both directions at each location. A missing receipt means delivery is uncertain.
