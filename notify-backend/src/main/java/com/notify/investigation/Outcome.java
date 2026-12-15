package com.notify.investigation;

/**
 * How a closed investigation ended (UC-10). DEATH_CONFIRMED is NTF-40 (US-03.3); CLIENT_ALIVE is
 * NTF-41 (US-03.4) and is not accepted by the close API yet.
 */
public enum Outcome {
    DEATH_CONFIRMED,
    CLIENT_ALIVE
}
