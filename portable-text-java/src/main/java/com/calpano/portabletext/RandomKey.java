package com.calpano.portabletext;

/**
 * Twelve random hex digits. Keys need only be unique within a document, not unguessable, so {@link Math#random()} is
 * enough, and it is there in JavaScript too.
 */
final class RandomKey {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private RandomKey() {}

    static String get() {
        char[] out = new char[12];
        for (int i = 0; i < out.length; i++) {
            out[i] = HEX[(int) (Math.random() * 16)];
        }
        return new String(out);
    }
}
