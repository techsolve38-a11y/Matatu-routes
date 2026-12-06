"""Synthesises the app's original built-in alert tones (no third-party audio)."""
import math, struct, sys, wave
RATE = 22050

def env(i, n, attack=0.01, release=0.05):
    t = i / RATE; T = n / RATE
    a = min(1.0, t / attack) if attack > 0 else 1.0
    r = min(1.0, (T - t) / release) if release > 0 else 1.0
    return max(0.0, min(a, r))

def tone(freqs, dur, vol=0.6, attack=0.01, release=0.05, harmonics=(1.0,)):
    n = int(dur * RATE); out = []
    for i in range(n):
        t = i / RATE
        s = sum(h * math.sin(2 * math.pi * f * (k + 1) * t) for f in freqs for k, h in enumerate(harmonics))
        s /= (len(freqs) * sum(harmonics))
        out.append(s * vol * env(i, n, attack, release))
    return out

def silence(d): return [0.0] * int(d * RATE)

def write(path, samples):
    with wave.open(path, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(b''.join(struct.pack('<h', int(max(-1, min(1, s)) * 32767)) for s in samples))

out = sys.argv[1]
# Chime: rising three-note major arpeggio with bell-like decay.
chime = []
for f in (659.25, 830.61, 987.77):
    chime += tone([f], 0.45, 0.7, 0.005, 0.4, harmonics=(1.0, 0.35, 0.15))
chime += silence(0.6)
write(f"{out}/tone_chime.wav", chime)
# Classic: fast double beeps.
classic = []
for _ in range(2):
    for _ in range(2):
        classic += tone([1046.5], 0.12, 0.75, 0.003, 0.02, harmonics=(1.0, 0.25)) + silence(0.08)
    classic += silence(0.35)
write(f"{out}/tone_classic.wav", classic)
# Pulse: urgent alternating two-tone siren-like pulse.
pulse = []
for _ in range(4):
    pulse += tone([880.0], 0.18, 0.8, 0.005, 0.03, harmonics=(1.0, 0.3)) + tone([1174.66], 0.18, 0.8, 0.005, 0.03, harmonics=(1.0, 0.3))
pulse += silence(0.3)
write(f"{out}/tone_pulse.wav", pulse)
# Gentle: soft two-note marimba-like motif.
gentle = tone([523.25], 0.5, 0.55, 0.01, 0.45, harmonics=(1.0, 0.1)) + tone([783.99], 0.8, 0.55, 0.01, 0.7, harmonics=(1.0, 0.1)) + silence(0.7)
write(f"{out}/tone_gentle.wav", gentle)
