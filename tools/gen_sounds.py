"""Synthesise the Voyager's own sound effects (no stock Minecraft sounds) and write sounds.json.

Nine mono OGG files under resources/assets/voyager/sounds/ - Minecraft only attenuates mono
sounds by distance, so everything here is mono:

  rocket_ignition   engines light under the skirt, building rumble and crackle   (~2.0 s)
  rocket_launch     lift-off: blast, roar fading upwards                         (~5.0 s)
  rocket_landing    roar approaching from above, braking                         (~3.2 s)
  rocket_touchdown  thud, clank and a hiss of steam                              (~1.8 s)
  gate_charge       the ring hums and shimmers, gathering End light              (~2.2 s)
  gate_warp         the flash: crack, zap and a ringing tail                     (~1.6 s)
  runes_wake        Wizard's Tower: a soft pad and a rising ring of chimes       (~3.2 s)
  star_rise         the shooting star leaves: a bloom of bells, a whoosh away    (~3.4 s)
  star_fall         a falling star comes in and lands softly in a chord          (~3.6 s)

Timings match fx/Effects.java: ROCKET_LIFTOFF_TICK=30 (1.5 s), ROCKET_TOUCHDOWN_TICK=60 (3.0 s),
GATE_VANISH_TICK=40 (2.0 s), GATE_APPEAR_TICK=30 (1.5 s, gate_charge is played pitched up there),
TOWER_RUNES_TICKS=60 (3.0 s of runes_wake), TOWER_IMPACT_TICK=40 (star_fall lands at 2.0 s).

    python tools/gen_sounds.py               makes only the sounds whose .ogg is missing
    python tools/gen_sounds.py star_fall     makes the named ones again (and the missing ones)
    python tools/gen_sounds.py --all         makes every one again

sounds.json is always written with all nine. The six older sounds draw their noise from one shared
seed in the order above, so only --all reproduces them; the three tower sounds have a seed of their
own and come out the same whenever they are made. A released .ogg is left alone unless named.
"""
import json
import os
import subprocess

import numpy as np
from scipy import signal

SR = 44100
import paths

OUT = paths.res("assets", "voyager", "sounds")
RNG = np.random.default_rng(20260902)
# the tower's sounds have noise of their own, so making them never shifts the older sounds' noise
TOWER_RNG = np.random.default_rng(20261130)


def t(dur):
    return np.arange(int(dur * SR)) / SR


def white(dur):
    return RNG.standard_normal(int(dur * SR))


def brown(dur):
    x = np.cumsum(white(dur))
    x -= np.linspace(x[0], x[-1], len(x))          # remove drift
    x = highpass(x, 35, order=2)                   # no inaudible sub-bass eating the headroom
    return x / (np.max(np.abs(x)) + 1e-9)


def lowpass(x, cutoff, order=2):
    sos = signal.butter(order, cutoff / (SR / 2), btype="low", output="sos")
    return signal.sosfilt(sos, x)


def highpass(x, cutoff, order=2):
    sos = signal.butter(order, cutoff / (SR / 2), btype="high", output="sos")
    return signal.sosfilt(sos, x)


def bandpass(x, lo, hi, order=2):
    sos = signal.butter(order, [lo / (SR / 2), hi / (SR / 2)], btype="band", output="sos")
    return signal.sosfilt(sos, x)


def varying_lowpass(x, cutoffs):
    """One-pole low-pass whose cutoff (Hz, one per sample) changes over time."""
    alpha = 1.0 - np.exp(-2.0 * np.pi * np.asarray(cutoffs) / SR)
    y = np.empty_like(x)
    acc = 0.0
    for i in range(len(x)):
        acc += alpha[i] * (x[i] - acc)
        y[i] = acc
    return y


def sweep(f0, f1, dur, exp=True):
    """Sine whose frequency glides from f0 to f1."""
    tt = t(dur)
    if exp:
        f = f0 * (f1 / f0) ** (tt / dur)
    else:
        f = f0 + (f1 - f0) * tt / dur
    phase = 2 * np.pi * np.cumsum(f) / SR
    return np.sin(phase), f


def env(points, dur):
    """Piecewise-linear envelope from (time, value) points."""
    tt = t(dur)
    xs, ys = zip(*points)
    return np.interp(tt, xs, ys)


def crackle(dur, density_curve, lo=800, hi=5000):
    """Random pops, band-limited: rocket exhaust crackle. density_curve: pops per second per sample."""
    n = int(dur * SR)
    out = np.zeros(n)
    dens = np.asarray(density_curve)
    hits = RNG.random(n) < dens / SR
    idx = np.nonzero(hits)[0]
    for i in idx:
        length = RNG.integers(20, 90)
        pop = RNG.standard_normal(length) * np.exp(-np.arange(length) / (length / 3))
        end = min(n, i + length)
        out[i:end] += pop[: end - i] * RNG.uniform(0.4, 1.0)
    return bandpass(out, lo, hi)


def fade(x, ms_in=5, ms_out=30):
    n_in = int(SR * ms_in / 1000)
    n_out = int(SR * ms_out / 1000)
    x = x.copy()
    x[:n_in] *= np.linspace(0, 1, n_in)
    x[-n_out:] *= np.linspace(1, 0, n_out)
    return x


def normalize(x, peak=0.89):
    return x / (np.max(np.abs(x)) + 1e-9) * peak


def soft(x, drive=1.0):
    return np.tanh(x * drive) / np.tanh(drive)


# ------------------------------------------------------------------ the sounds

def rocket_ignition():
    dur = 2.0
    tt = t(dur)
    rumble = varying_lowpass(brown(dur), 90 + 260 * (tt / dur) ** 2)
    rumble *= env([(0, 0.15), (0.3, 0.4), (1.2, 0.8), (2.0, 1.0)], dur)
    pops = crackle(dur, 8 + 110 * (tt / dur) ** 2) * env([(0, 0.1), (2.0, 0.7)], dur)
    whine, _ = sweep(55, 190, dur)
    whine *= 0.18 * env([(0, 0), (0.5, 0.2), (2.0, 1.0)], dur)
    thump = np.sin(2 * np.pi * 42 * tt) * np.exp(-tt * 9) * 0.9
    hiss = highpass(white(dur), 1800) * 0.06 * env([(0, 0), (0.4, 1), (2.0, 1)], dur)
    mix = rumble * 1.0 + pops * 0.8 + whine + thump + hiss
    return fade(normalize(soft(mix, 1.4)), 5, 40)


def rocket_launch():
    dur = 5.0
    tt = t(dur)
    # blast at t=0
    blast = white(dur) * np.exp(-tt * 14) * 1.2
    boom = np.sin(2 * np.pi * 38 * tt) * np.exp(-tt * 3.5) * 1.3
    # roar: bright at first, then muffled and quieter as it climbs away
    cutoff = 900 * np.exp(-tt * 0.55) + 120
    roar = varying_lowpass(brown(dur) * 0.6 + white(dur) * 0.4, cutoff)
    roar *= env([(0, 0.9), (0.9, 1.0), (1.8, 0.85), (3.2, 0.35), (5.0, 0.03)], dur)
    pops = crackle(dur, 140 * np.exp(-tt * 0.8) + 4) * env([(0, 0.8), (2.0, 0.5), (5.0, 0.05)], dur)
    # engine tone dropping (doppler as it recedes)
    tone, _ = sweep(115, 62, dur)
    tone *= 0.22 * env([(0, 0.6), (1.5, 1.0), (5.0, 0.0)], dur)
    mix = blast + boom + roar * 1.1 + pops * 0.7 + tone
    return fade(normalize(soft(mix, 1.6)), 3, 200)


def rocket_landing():
    dur = 3.2
    tt = t(dur)
    # from far above: quiet and muffled, then loud and bright; braking burn peaks at 3.0 s
    p = np.clip(tt / 3.0, 0, 1)
    cutoff = 150 + 850 * p ** 2
    roar = varying_lowpass(brown(dur) * 0.6 + white(dur) * 0.4, cutoff)
    roar *= env([(0, 0.04), (1.0, 0.18), (2.2, 0.6), (2.9, 1.0), (3.05, 0.9), (3.2, 0.25)], dur)
    pops = crackle(dur, 4 + 120 * p ** 2) * env([(0, 0.05), (3.0, 0.7), (3.2, 0.2)], dur)
    tone, _ = sweep(60, 118, dur)
    tone *= 0.2 * env([(0, 0.2), (2.8, 1.0), (3.2, 0.3)], dur)
    mix = roar * 1.1 + pops * 0.7 + tone
    return fade(normalize(soft(mix, 1.5)), 40, 80)


def rocket_touchdown():
    dur = 1.8
    tt = t(dur)
    thud = np.sin(2 * np.pi * 48 * tt) * np.exp(-tt * 7) * 1.4
    burst = lowpass(white(dur), 1500) * np.exp(-tt * 18) * 1.0
    # metal clank of the clamps
    clank = np.zeros_like(tt)
    for delay, freq, amp in ((0.05, 620, 0.5), (0.11, 930, 0.35), (0.19, 410, 0.3)):
        m = tt >= delay
        clank[m] += np.sin(2 * np.pi * freq * (tt[m] - delay)) * np.exp(-(tt[m] - delay) * 22) * amp
    hiss = highpass(white(dur), 2500) * env([(0, 0), (0.15, 0.55), (0.6, 0.35), (1.8, 0.0)], dur)
    mix = thud + burst + clank + hiss
    return fade(normalize(soft(mix, 1.3)), 2, 120)


def gate_charge():
    dur = 2.2
    tt = t(dur)
    base, f = sweep(48, 230, dur)
    phase = np.cumsum(f) / SR
    vib = 1 + 0.004 * np.sin(2 * np.pi * 5.5 * tt)
    hum = np.zeros_like(tt)
    for k, a in ((1, 1.0), (2, 0.5), (3, 0.3), (5, 0.16), (7, 0.08)):
        hum += a * np.sin(2 * np.pi * k * phase * vib)
    hum *= env([(0, 0.15), (0.8, 0.5), (1.8, 0.95), (2.2, 1.0)], dur)
    shimmer = np.zeros_like(tt)
    for freq, rate, a in ((1480, 6.2, 0.35), (2210, 8.7, 0.3), (2960, 5.1, 0.22), (3720, 7.3, 0.16)):
        trem = 0.5 + 0.5 * np.sin(2 * np.pi * rate * tt + freq)
        shimmer += a * np.sin(2 * np.pi * freq * tt) * trem
    shimmer *= env([(0, 0.0), (0.6, 0.15), (2.2, 0.8)], dur)
    whoosh = bandpass(white(dur), 250, 2600)
    whoosh = varying_lowpass(whoosh, 300 + 2600 * (tt / dur) ** 2)
    whoosh *= env([(0, 0.0), (1.0, 0.2), (2.2, 0.9)], dur)
    mix = hum * 0.9 + shimmer * 0.5 + whoosh * 0.7
    return fade(normalize(soft(mix, 1.2)), 30, 20)


def gate_warp():
    dur = 1.6
    tt = t(dur)
    crack = white(dur) * np.exp(-tt * 60) * 1.5
    zap, _ = sweep(2600, 180, dur)
    zap = soft(zap * 2.5, 2.0) * np.exp(-tt * 7) * 0.9
    chirp, _ = sweep(380, 1400, dur)
    chirp *= np.exp(-tt * 5) * 0.35 * (tt > 0.04)
    thump = np.sin(2 * np.pi * 55 * tt) * np.exp(-tt * 6) * 0.9
    ring = np.zeros_like(tt)
    for freq, a, dec in ((660, 0.3, 3.2), (990, 0.22, 3.6), (1320, 0.16, 4.2), (1980, 0.1, 5.0)):
        ring += a * np.sin(2 * np.pi * freq * tt) * np.exp(-tt * dec)
    ring *= (tt > 0.06)
    sparkle = highpass(white(dur), 5000) * np.exp(-tt * 4) * 0.12
    mix = crack + zap + chirp + thump + ring + sparkle
    return fade(normalize(soft(mix, 1.4)), 1, 150)


# ------------------------------------------------------------------ the Wizard's Tower: soft and magical, no thunder

def tower_noise(dur):
    return TOWER_RNG.standard_normal(int(dur * SR))


def bell(freq, dur, decay=2.6, bright=1.0):
    """A soft glass-bell chime: inharmonic partials, the high ones dying first, a gentle attack."""
    tt = t(dur)
    out = np.zeros_like(tt)
    for ratio, a in ((1.0, 1.0), (2.76, 0.32 * bright), (5.40, 0.14 * bright), (8.93, 0.05 * bright)):
        out += a * np.sin(2 * np.pi * freq * ratio * tt) * np.exp(-tt * decay * ratio ** 0.5)
    return out * np.minimum(1.0, tt / 0.006)


def put(buf, sig, at):
    """Adds sig into buf from second `at` on (what runs past the end is cut)."""
    i = int(at * SR)
    end = min(len(buf), i + len(sig))
    if i < end:
        buf[i:end] += sig[: end - i]


def sparkles(dur, density_curve, lo=3200, hi=7400):
    """Tiny high pings, like light glinting. density_curve: pings per second, one value per sample."""
    n = int(dur * SR)
    out = np.zeros(n)
    hits = np.nonzero(TOWER_RNG.random(n) < np.asarray(density_curve) / SR)[0]
    ping_t = np.arange(int(0.05 * SR)) / SR
    for i in hits:
        freq = TOWER_RNG.uniform(lo, hi)
        ping = np.sin(2 * np.pi * freq * ping_t) * np.exp(-ping_t * 70) * TOWER_RNG.uniform(0.3, 1.0)
        put(out, ping, i / SR)
    return out


def airy(dur, cutoffs, lo=500):
    """A breath of air: noise above lo Hz under a low-pass whose cutoff (Hz, one per sample) moves."""
    return varying_lowpass(highpass(tower_noise(dur), lo, order=2), cutoffs)


def runes_wake():
    dur = 3.2
    tt = t(dur)
    # a pad in D lydian, breathing in
    pad = np.zeros_like(tt)
    for freq, a in ((293.66, 0.5), (440.0, 0.4), (554.37, 0.25), (659.25, 0.22), (830.61, 0.12)):
        trem = 0.75 + 0.25 * np.sin(2 * np.pi * 0.9 * tt + freq)
        pad += a * np.sin(2 * np.pi * freq * tt * (1 + 0.002 * np.sin(2 * np.pi * 4.6 * tt))) * trem
    pad *= env([(0, 0.0), (0.6, 0.45), (2.4, 0.55), (3.2, 0.0)], dur)
    # the runes: a rising ring of chimes, one after another (the candles light over 3 s)
    chimes = np.zeros_like(tt)
    notes = (587.33, 659.25, 739.99, 880.0, 987.77, 1174.66, 1318.51, 1479.98)
    for k, freq in enumerate(notes):
        put(chimes, bell(freq, 1.6, decay=2.4) * (0.55 + 0.06 * k), 0.12 + k * 0.33)
    breath = airy(dur, 900 + 2600 * (tt / dur) ** 1.5) * env([(0, 0.0), (1.0, 0.25), (2.8, 0.4), (3.2, 0.0)], dur)
    glints = sparkles(dur, 6 + 40 * (tt / dur) ** 2) * 0.35
    mix = pad * 0.55 + chimes * 0.8 + breath * 0.35 + glints
    return fade(normalize(soft(mix, 1.1), 0.8), 40, 120)


def star_rise():
    dur = 3.4
    tt = t(dur)
    # the vanish: a bright bloom of bells
    bloom = np.zeros_like(tt)
    for freq, a in ((1174.66, 0.6), (1760.0, 0.45), (2349.32, 0.3), (1479.98, 0.35)):
        bloom += a * bell(freq, dur, decay=3.2, bright=0.8)
    # the star climbs away: a whoosh opening up fast, then thinning out with the distance
    whoosh = airy(dur, 600 + 3800 * np.exp(-((tt - 0.45) / 0.35) ** 2) + 900 * np.exp(-tt * 0.8), lo=350)
    whoosh *= env([(0, 0.0), (0.12, 0.6), (0.5, 1.0), (1.4, 0.45), (3.0, 0.05), (3.4, 0.0)], dur)
    # a glissando of light going up and away
    gliss, _ = sweep(700, 2600, dur)
    gliss *= env([(0, 0.0), (0.2, 0.3), (1.2, 0.22), (2.6, 0.04), (3.4, 0.0)], dur)
    glints = sparkles(dur, 120 * np.exp(-tt * 1.2) + 4) * 0.45
    mix = bloom * 0.7 + whoosh * 0.6 + gliss * 0.4 + glints
    return fade(normalize(soft(mix, 1.1), 0.82), 3, 250)


def star_fall():
    dur = 3.6
    land = 2.0          # TOWER_IMPACT_TICK = 40
    tt = t(dur)
    before = np.clip(tt / land, 0, 1)
    # coming in from far: the air opens up and grows louder as it nears
    whoosh = airy(dur, 500 + 3600 * before ** 2.2, lo=300)
    whoosh *= env([(0, 0.02), (1.0, 0.25), (1.8, 0.85), (land, 1.0), (land + 0.25, 0.15), (dur, 0.0)], dur)
    gliss, _ = sweep(2400, 650, land)
    gliss = np.concatenate([gliss, np.zeros(len(tt) - len(gliss))])
    gliss *= env([(0, 0.0), (0.4, 0.18), (1.8, 0.3), (land, 0.0), (dur, 0.0)], dur)
    # the landing: no thud - a soft chord blooming out of the circle, and a warm low swell under it
    chord = np.zeros_like(tt)
    for freq, a in ((587.33, 0.55), (880.0, 0.45), (1174.66, 0.35), (1479.98, 0.25), (1760.0, 0.15)):
        put(chord, bell(freq, dur - land, decay=1.6, bright=0.7) * a, land)
    swell_t = t(dur - land)
    swell = np.sin(2 * np.pi * 146.83 * swell_t) * np.minimum(1, swell_t / 0.03) * np.exp(-swell_t * 2.2) * 0.5
    low = np.zeros_like(tt)
    put(low, swell, land)
    glints = sparkles(dur, 3 + 160 * np.exp(-np.maximum(tt - land, 0) * 2.5) * (tt >= land)) * 0.4
    mix = whoosh * 0.55 + gliss * 0.35 + chord * 0.85 + low + glints
    return fade(normalize(soft(mix, 1.1), 0.82), 60, 300)


SOUNDS = {
    "rocket_ignition": rocket_ignition,
    "rocket_launch": rocket_launch,
    "rocket_landing": rocket_landing,
    "rocket_touchdown": rocket_touchdown,
    "gate_charge": gate_charge,
    "gate_warp": gate_warp,
    "runes_wake": runes_wake,
    "star_rise": star_rise,
    "star_fall": star_fall,
}


def write_ogg(name, samples):
    os.makedirs(OUT, exist_ok=True)
    wav = paths.out(f"{name}.wav")
    from scipy.io import wavfile
    wavfile.write(wav, SR, (np.clip(samples, -1, 1) * 32767).astype(np.int16))
    ogg = os.path.join(OUT, f"{name}.ogg")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", wav, "-ac", "1", "-c:a", "libvorbis", "-q:a", "5", ogg], check=True)
    return ogg


def main(argv):
    every = "--all" in argv
    named = [a for a in argv if not a.startswith("--")]
    unknown = [n for n in named if n not in SOUNDS]
    if unknown:
        raise SystemExit(f"no such sound: {', '.join(unknown)} (known: {', '.join(SOUNDS)})")
    for name, fn in SOUNDS.items():
        if not (every or name in named or not os.path.exists(os.path.join(OUT, f"{name}.ogg"))):
            print(f"{name}: kept as it is")
            continue
        samples = fn()
        path = write_ogg(name, samples)
        print(f"{name}: {len(samples) / SR:.2f} s, peak {np.max(np.abs(samples)):.2f}, {os.path.getsize(path) // 1024} KB")
    sounds_json = {
        name: {"subtitle": f"subtitles.voyager.{name}", "sounds": [{"name": f"voyager:{name}", "stream": False}]}
        for name in SOUNDS
    }
    # LF on every system, as the file is in git
    with open(paths.res("assets", "voyager", "sounds.json"), "w", newline="\n") as f:
        json.dump(sounds_json, f, indent=2)
    print("sounds.json written")


if __name__ == "__main__":
    import sys
    main(sys.argv[1:])
