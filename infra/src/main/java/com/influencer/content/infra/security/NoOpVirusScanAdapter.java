package com.influencer.content.infra.security;

import com.influencer.content.core.application.port.out.VirusScanPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * Fallback khi không bật ClamAV (dev máy không có Docker): trả SKIPPED —
 * upload vẫn đi qua các tầng validate khác (magic bytes, size, extension).
 */
@Component
@ConditionalOnProperty(name = "app.clamav.enabled", havingValue = "false", matchIfMissing = true)
public class NoOpVirusScanAdapter implements VirusScanPort {

    @Override
    public ScanResult scan(byte[] data) {
        return ScanResult.SKIPPED;
    }

    @Override
    public ScanResult scan(java.io.InputStream data) {
        return ScanResult.SKIPPED;
    }
}
