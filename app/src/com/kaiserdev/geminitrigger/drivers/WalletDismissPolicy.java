package com.kaiserdev.geminitrigger.drivers;

/**
 * Immutable OEM timing & dismissal strategy for double-power Wallet overlays.
 * Encapsulates the exact differences between Vivo OriginOS and OPPO/OnePlus ColorOS.
 */
public final class WalletDismissPolicy {

    public final boolean frame0Back;
    public final long pollMs;
    public final long firstBackDelayMs;
    public final long backRetryGapMs;
    public final int maxBacks;
    public final long coldStartWaitMs;
    public final long coldStartAfterBackWaitMs;
    public final long settleDelayMs;
    public final long extraMultiBackSettleMs;
    public final boolean allowRetryWithoutActiveFocus;
    public final boolean skipBlindCtsVerifyRetry;

    public WalletDismissPolicy(
            boolean frame0Back,
            long pollMs,
            long firstBackDelayMs,
            long backRetryGapMs,
            int maxBacks,
            long coldStartWaitMs,
            long coldStartAfterBackWaitMs,
            long settleDelayMs,
            long extraMultiBackSettleMs,
            boolean allowRetryWithoutActiveFocus,
            boolean skipBlindCtsVerifyRetry
    ) {
        this.frame0Back = frame0Back;
        this.pollMs = pollMs;
        this.firstBackDelayMs = firstBackDelayMs;
        this.backRetryGapMs = backRetryGapMs;
        this.maxBacks = maxBacks;
        this.coldStartWaitMs = coldStartWaitMs;
        this.coldStartAfterBackWaitMs = coldStartAfterBackWaitMs;
        this.settleDelayMs = settleDelayMs;
        this.extraMultiBackSettleMs = extraMultiBackSettleMs;
        this.allowRetryWithoutActiveFocus = allowRetryWithoutActiveFocus;
        this.skipBlindCtsVerifyRetry = skipBlindCtsVerifyRetry;
    }
}
