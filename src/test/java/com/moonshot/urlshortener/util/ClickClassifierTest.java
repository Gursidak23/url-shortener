package com.moonshot.urlshortener.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClickClassifierTest {

    private static final String CHROME_MAC = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36";
    private static final String SAFARI_IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) "
            + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
    private static final String EDGE_WIN = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36 Edg/129.0.0.0";
    private static final String ANDROID_TABLET = "Mozilla/5.0 (Linux; Android 14; SM-X710) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/129.0.0.0 Safari/537.36";

    @Test
    void classifiesDevices() {
        assertThat(ClickClassifier.device(CHROME_MAC)).isEqualTo("desktop");
        assertThat(ClickClassifier.device(SAFARI_IPHONE)).isEqualTo("mobile");
        assertThat(ClickClassifier.device(ANDROID_TABLET)).isEqualTo("tablet");
        assertThat(ClickClassifier.device("curl/8.7.1")).isEqualTo("bot");
        assertThat(ClickClassifier.device(null)).isEqualTo("unknown");
    }

    @Test
    void classifiesBrowsersInPrecedenceOrder() {
        assertThat(ClickClassifier.browser(CHROME_MAC)).isEqualTo("Chrome");
        assertThat(ClickClassifier.browser(SAFARI_IPHONE)).isEqualTo("Safari");
        assertThat(ClickClassifier.browser(EDGE_WIN)).isEqualTo("Edge");
        assertThat(ClickClassifier.browser("curl/8.7.1")).isEqualTo("Script");
        assertThat(ClickClassifier.browser("")).isEqualTo("Unknown");
    }

    @Test
    void reducesReferrerToHost() {
        assertThat(ClickClassifier.referrerHost("https://www.Example.com/a?b=c")).isEqualTo("example.com");
        assertThat(ClickClassifier.referrerHost("https://news.ycombinator.com/item?id=1")).isEqualTo("news.ycombinator.com");
        assertThat(ClickClassifier.referrerHost(null)).isNull();
        assertThat(ClickClassifier.referrerHost("not a url")).isNull();
    }
}
