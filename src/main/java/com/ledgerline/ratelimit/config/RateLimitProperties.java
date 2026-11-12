package com.ledgerline.ratelimit.config;

import com.ledgerline.ratelimit.enums.RateLimitFailurePolicy;
import com.ledgerline.ratelimit.enums.RateLimitTier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "ledgerline.rate-limit")
public class RateLimitProperties {

    private boolean enabled = true;
    private RateLimitFailurePolicy failurePolicy = RateLimitFailurePolicy.FAIL_OPEN;
    private TierConfig auth = new TierConfig(10, 60);
    private TierConfig financial = new TierConfig(30, 60);
    private TierConfig defaultTier = new TierConfig(120, 60);

    public RateLimitProperties() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public RateLimitFailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public void setFailurePolicy(RateLimitFailurePolicy failurePolicy) {
        this.failurePolicy = failurePolicy;
    }

    public TierConfig getAuth() {
        return auth;
    }

    public void setAuth(TierConfig auth) {
        this.auth = auth;
    }

    public TierConfig getFinancial() {
        return financial;
    }

    public void setFinancial(TierConfig financial) {
        this.financial = financial;
    }

    public TierConfig getDefaultTier() {
        return defaultTier;
    }

    public void setDefaultTier(TierConfig defaultTier) {
        this.defaultTier = defaultTier;
    }

    public TierConfig getConfigForTier(RateLimitTier tier) {
        return switch (tier) {
            case AUTH -> auth;
            case FINANCIAL -> financial;
            case GENERAL -> defaultTier;
        };
    }

    public static class TierConfig {
        private int limit;
        private int windowSeconds;

        public TierConfig() {
        }

        public TierConfig(int limit, int windowSeconds) {
            this.limit = limit;
            this.windowSeconds = windowSeconds;
        }

        public int getLimit() {
            return limit;
        }

        public void setLimit(int limit) {
            this.limit = limit;
        }

        public int getWindowSeconds() {
            return windowSeconds;
        }

        public void setWindowSeconds(int windowSeconds) {
            this.windowSeconds = windowSeconds;
        }
    }
}

