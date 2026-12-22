#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p nearby-guide/data nearby-guide/screens
for file in setup aware yes announcing range rejected;do
 cp "roomtone-presence/out/frames/$file.png" "nearby-guide/screens/presence-$file.png"
done
for file in compare arrived unknown;do
 cp "roomtone-note/out/frames/$file.png" "nearby-guide/screens/note-$file.png"
done
java -cp roomtone-presence/out/tests roomtone.presence.FaultStudy >nearby-guide/data/last-burst.csv
java -cp roomtone-presence/out/tests roomtone.presence.SamplingStudy >nearby-guide/data/timing.csv
java -cp roomtone-note/out/tests roomtone.note.SamplingStudy >nearby-guide/data/notes.csv
java -cp roomtone-presence/out/tests roomtone.presence.PulseTuning holdout >nearby-guide/data/timing-comparison.txt
java -cp roomtone-note/out/tests roomtone.note.InterruptionStudy >nearby-guide/data/interruptions.txt
python3 nearby-guide/build.py
