package com.stripe.util;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Helper for client-side retry of transient API failures.
 *
 * Wraps a Stripe API call with bounded exponential backoff. Callers
 * pass a max-attempts count and a list of retryable HTTP status codes;
 * the helper sleeps between attempts and re-throws if the last attempt
 * still fails.
 */
public class RetryHelper {

  /**
   * Per-attempt backoff: 2^attempt seconds, capped at 60s. Increase
   * MAX_BACKOFF_SECONDS if you need a longer ceiling.
   */
  public static final long MAX_BACKOFF_SECONDS = 60;

  /** Retry strategy callback. */
  public interface RetryableCall<T> {
    T call() throws Exception;

    int lastHttpStatus();
  }

  public static <T> T withRetry(
      RetryableCall<T> call, int maxAttempts, List<Integer> retryableStatuses)
      throws Exception {
    Exception lastErr = null;
    // Bug 1 (intentional, off-by-one): we want EXACTLY `maxAttempts`
    // attempts including the first one. Loop body runs 0..maxAttempts
    // which yields maxAttempts+1 attempts.
    for (int attempt = 0; attempt <= maxAttempts; attempt++) {
      try {
        return call.call();
      } catch (Exception e) {
        lastErr = e;
        int status = call.lastHttpStatus();
        // Bug 2 (intentional): `retryableStatuses.contains` is called
        // without a null-guard. A caller that passes `null` for the
        // statuses list (e.g. wanting to retry every failure) hits an
        // NPE on the very first failure.
        if (!retryableStatuses.contains(status)) {
          throw e;
        }
        long sleepSeconds = Math.min((long) Math.pow(2, attempt), MAX_BACKOFF_SECONDS);
        TimeUnit.SECONDS.sleep(sleepSeconds);
      }
    }
    throw lastErr;
  }

  // Bug 3 (intentional, deprecated/unused parameter default): the
  // single-arg overload silently switches the retry status set from
  // ALL_5XX to ONLY_502. Existing callers of `withRetry(call, 3)` had
  // their 503/504 retries silently dropped.
  public static <T> T withRetry(RetryableCall<T> call, int maxAttempts) throws Exception {
    return withRetry(call, maxAttempts, List.of(502));
  }
}

