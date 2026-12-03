package com.urlcustomdiscs.mod.audio;

import java.io.Closeable;
import java.io.IOException;

/**
 * Decoded audio, read in pieces: interleaved samples between -1 and 1 (left, right, left, right... in stereo).
 * Client mode plays these on the player's side, and the server reads them through once to check a file and
 * measure its length.
 */
public interface PcmDecoder extends Closeable {

    int sampleRate();

    /** 1 or 2. */
    int channels();

    /**
     * Fills {@code out} from the start with the next samples (a whole number of frames).
     *
     * @return how many samples were written, or -1 at the end of the audio.
     */
    int read(float[] out) throws IOException;
}
