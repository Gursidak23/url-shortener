package com.moonshot.urlshortener.idgen;

/**
 * Strategy for producing the monotonic numeric id that is Base62-encoded into a
 * short code. Implementations: {@link DbSequenceIdGenerator} (Postgres sequence)
 * and {@code KgsIdGenerator} (Redis range-reservation, added in the KGS phase).
 */
public interface IdGenerator {

    /**
     * @return the next unique number to encode (already offset so codes are >= 7 chars).
     */
    long nextId();
}
