package com.sith.os;

/** What a touch instrument plays through. Views know nothing of songs, tracks or the engine. Notes are numbered along the open scale, 0 the lowest. */
interface SynthHand {
    /** How many notes there are, at least 8, and how many make an octave. */
    int count(); int octave();
    String name(int note); boolean root(int note);
    /** The track's colour, how loud it is now (0 to 1), and its sound, only to be read. */
    int hue(); float level(); SynthPatch sound();
    /** A finger (0 to 9) plays a note, or moves to another one: the old one is let go for you. */
    void on(int finger, int note, float vel);
    /** Three notes built in the key on a note. */
    void chord(int finger, int note, float vel);
    void off(int finger);
    /** Bends the sound while it is held: brighter (-2 to 2), shape (0 to 1), shiver (0 to 1). All 0 at rest. */
    void shape(float bright, float shape, float shiver);
}
