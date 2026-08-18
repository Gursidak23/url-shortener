package com.moonshot.urlshortener.codec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Base62CodecTest {

    @Test
    void encodesZero() {
        assertThat(Base62Codec.encode(0)).isEqualTo("0");
    }

    @Test
    void decodesZero() {
        assertThat(Base62Codec.decode("0")).isZero();
    }

    @Test
    void encodesBaseBoundary() {
        assertThat(Base62Codec.encode(62)).isEqualTo("10");
        assertThat(Base62Codec.encode(61)).isEqualTo("z");
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 61L, 62L, 63L, 12_345L, 56_800_235_584L, 3_521_614_606_207L})
    void roundTrips(long value) {
        assertThat(Base62Codec.decode(Base62Codec.encode(value))).isEqualTo(value);
    }

    @Test
    void offsetValueProducesSevenCharCode() {
        // 62^6 is the smallest 7-character code.
        assertThat(Base62Codec.encode(56_800_235_584L)).isEqualTo("1000000").hasSize(7);
        assertThat(Base62Codec.encode(3_521_614_606_207L)).isEqualTo("zzzzzzz").hasSize(7);
    }

    @Test
    void rejectsInvalidCharacter() {
        assertThatThrownBy(() -> Base62Codec.decode("ab-c"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNegativeValue() {
        assertThatThrownBy(() -> Base62Codec.encode(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
