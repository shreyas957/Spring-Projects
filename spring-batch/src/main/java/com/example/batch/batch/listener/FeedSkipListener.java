package com.example.batch.batch.listener;

import com.example.batch.domain.Payment;
import com.example.batch.domain.PaymentCsvRow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.listener.SkipListener;
import org.springframework.stereotype.Component;

/**
 * Called whenever an item is skipped. Production code would write rejects to a reject file or table.
 *
 * <p><b>LEARN:</b> skip callbacks are invoked at commit time of the chunk, not at the moment of failure.
 */
@Slf4j
@Component
public class FeedSkipListener implements SkipListener<PaymentCsvRow, Payment> {

    @Override
    public void onSkipInRead(Throwable t) {
        log.warn("SKIP(read)    {}", t.getMessage());
    }

    @Override
    public void onSkipInProcess(PaymentCsvRow item, Throwable t) {
        log.warn("SKIP(process) {} -> {}", item.getPaymentRef(), t.getMessage());
    }

    @Override
    public void onSkipInWrite(Payment item, Throwable t) {
        log.warn("SKIP(write)   {} -> {}", item.getPaymentRef(), t.getMessage());
    }
}
