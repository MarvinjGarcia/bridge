#!/usr/bin/env python3
"""Writes the sound the phone makes when the Mac rings it.

    python3 android/tools/ring_sound.py android/app/src/main/res/raw/ring.wav

Four notes of a major chord, going up, each one struck softly and left to fade, like a small bell.
Then a silence, so that the sound can repeat without tiring. It is made here, with no recording,
so that it belongs to the project and can be changed by changing these numbers.
"""
import math
import struct
import sys
import wave

RATE = 44100
LENGTH = 2.8  # seconds, with the silence at the end

# When each note starts, its pitch in Hz, how loud it is and how long it takes to fade.
NOTES = [
    (0.00, 659.26, 0.80, 0.34),   # E5
    (0.17, 830.61, 0.85, 0.34),   # G sharp 5
    (0.34, 987.77, 0.90, 0.38),   # B5
    (0.51, 1318.51, 1.00, 0.62),  # E6, which is left to ring
]

# A bell is not one pure tone. These are its overtones: how many times the pitch, how loud next to
# it and how much sooner they fade. Few and quiet, so that it sounds round and not sharp.
PARTIALS = [(1.0, 1.00, 1.0), (2.0, 0.22, 0.45), (3.0, 0.07, 0.25), (4.2, 0.03, 0.15)]

ATTACK = 0.008  # seconds for a note to come in; struck at once it would click
PEAK = 0.62     # of the loudest a file can be


def note(at, start, pitch, loud, fade):
    time = at - start
    if time < 0:
        return 0.0
    rise = 0.5 - 0.5 * math.cos(math.pi * min(time / ATTACK, 1.0))
    value = 0.0
    for times, level, shorter in PARTIALS:
        value += level * math.exp(-time / (fade * shorter)) * math.sin(2 * math.pi * pitch * times * time)
    return loud * rise * value


def main(path):
    count = int(RATE * LENGTH)
    samples = [sum(note(index / RATE, *each) for each in NOTES) for index in range(count)]
    # The end must be silence, or the repetition would be heard as a click.
    tail = int(RATE * 0.05)
    for index in range(tail):
        samples[count - tail + index] *= 1 - index / tail
    scale = PEAK / max(abs(value) for value in samples)
    with wave.open(path, "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(RATE)
        out.writeframes(b"".join(struct.pack("<h", round(value * scale * 32767)) for value in samples))


if __name__ == "__main__":
    main(sys.argv[1])
