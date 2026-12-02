#!/usr/bin/env python3
"""Synthesise OWO Planner's sounds from scratch (no samples, no copyright).
Soft wood taps, a marimba chime and a bell arpeggio. Output: app/src/main/res/raw/*.ogg"""
import numpy as np, wave, subprocess, pathlib, tempfile

SR = 44100
OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res/raw"

def t(sec): return np.arange(int(SR * sec)) / SR

def env(n, attack=0.003, decay=0.1):
    x = np.arange(n) / SR
    a = np.clip(x / attack, 0, 1)
    return a * np.exp(-x / decay)

def marimba(f, sec=0.9, decay=0.28):
    x = t(sec)
    tone = np.sin(2*np.pi*f*x) + 0.25*np.sin(2*np.pi*f*3.93*x)*np.exp(-x/0.05)   # woody 4th partial dies fast
    return tone * env(len(x), 0.002, decay)

def bell(f, sec=2.2, decay=0.7):
    x = t(sec)
    parts = [(1, 1, 1), (2.0, 0.45, 0.6), (2.76, 0.3, 0.4), (5.4, 0.12, 0.2)]   # soft inharmonic bell
    tone = sum(a*np.sin(2*np.pi*f*r*x)*np.exp(-x/(decay*d)) for r, a, d in parts)
    return tone * np.clip(x / 0.004, 0, 1)

def noise(sec, lo, hi):
    n = int(SR*sec); spec = np.fft.rfft(np.random.default_rng(7).standard_normal(n))
    fr = np.fft.rfftfreq(n, 1/SR); spec[(fr < lo) | (fr > hi)] = 0
    return np.fft.irfft(spec, n)

def mix(*parts):
    n = max(len(p) + int(o*SR) for o, p in parts); y = np.zeros(n)
    for o, p in parts: s = int(o*SR); y[s:s+len(p)] += p
    return y

def save(name, y, peak_db=-6.0):
    y = y / (np.max(np.abs(y)) + 1e-9) * 10**(peak_db/20)
    fade = min(len(y), int(SR*0.01)); y[-fade:] *= np.linspace(1, 0, fade)
    with tempfile.NamedTemporaryFile(suffix=".wav") as tmp:
        with wave.open(tmp.name, "wb") as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
            w.writeframes((y*32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp.name, "-c:a", "libvorbis", "-q:a", "5",
                        str(OUT / f"{name}.ogg")], check=True)
    print(f"{name}.ogg  {len(y)/SR:.2f}s")

OUT.mkdir(parents=True, exist_ok=True)
# tick a step: a soft pencil-on-wood tap
x = t(0.09)
save("tick", np.sin(2*np.pi*1650*x)*env(len(x), 0.001, 0.018) + 0.35*noise(0.09, 2000, 6000)*env(len(x), 0.0005, 0.006), -9)
# untick: lower, softer
x = t(0.08)
save("untick", np.sin(2*np.pi*980*x)*env(len(x), 0.001, 0.015), -14)
# add a goal or a step: a small rising wooden pop
x = t(0.14); f = 520 + 380*np.clip(x/0.05, 0, 1)
save("add", np.sin(2*np.pi*np.cumsum(f)/SR)*env(len(x), 0.002, 0.04), -10)
# goal complete: two-note marimba chime, G5 then C6, with a quiet octave
save("complete", mix((0, marimba(783.99)), (0.11, marimba(1046.5, 1.1, 0.35)), (0.11, 0.25*marimba(2093.0, 0.6, 0.12))), -6)
# done for today (repeating goal): lighter, rising third, E6 to G6
save("daily", mix((0, marimba(1318.5, 0.6, 0.18)), (0.09, marimba(1568.0, 0.8, 0.25))), -9)
# keepsake: a gentle bell arpeggio C6 E6 G6 C7
save("keepsake", mix((0, bell(1046.5)), (0.13, bell(1318.5)), (0.26, bell(1568.0)), (0.42, 0.8*bell(2093.0, 2.4, 0.9))), -6)
# delete: a soft paper swoosh
x = t(0.26); e = np.sin(np.pi*np.clip(x/0.26, 0, 1))**2
save("delete", noise(0.26, 900, 5000)*e, -16)
# undo: the pop in reverse, falling
x = t(0.14); f = 900 - 380*np.clip(x/0.05, 0, 1)
save("undo", np.sin(2*np.pi*np.cumsum(f)/SR)*env(len(x), 0.002, 0.04), -10)
