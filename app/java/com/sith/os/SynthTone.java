package com.sith.os;

/** One note of an instrument with an engine of its own. Its sound then goes through the filter, envelopes and effects of every other synth. Pure Java; nothing may be allocated after the constructor. */
abstract class SynthTone {
    /** The sample next() just made, about -1 to 1. */
    float l, r;
    /** A fresh note: clears everything the last one left. no differs for each note, so voices don't start alike. */
    abstract void start(SynthPatch p, int no, float vel);
    /** Another note on the same voice: the sound goes on, with a new attack. */
    abstract void hit(SynthPatch p, float vel);
    /** Once every SynthCore.N samples. f: turns a sample; env: second envelope 0 to 1; lfo -1 to 1; bend: finger pressure 0 to 1; rate: 48000 or 96000. The knobs are p.m1 to p.m4, 0 to 1. */
    abstract void chunk(SynthPatch p, float f, float env, float lfo, float bend, float rate);
    abstract void next();
}
