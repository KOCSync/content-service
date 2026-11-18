package com.influencer.content.infra.security;

import com.influencer.content.core.application.port.out.VirusScanPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * SEC-8 — quét mã độc file upload bằng ClamAV daemon (clamd, giao thức INSTREAM
 * qua TCP 3310). Bật bằng {@code app.clamav.enabled=true} (env CLAMAV_ENABLED).
 * Scan lỗi (daemon chết/timeout) trả ERROR — use case quyết định chặn hay bỏ qua.
 */
@Component
@ConditionalOnProperty(name = "app.clamav.enabled", havingValue = "true")
public class ClamAvScanAdapter implements VirusScanPort {

    private static final Logger log = LoggerFactory.getLogger(ClamAvScanAdapter.class);
    private static final String INSTREAM_COMMAND = "zINSTREAM\0";
    private static final int CHUNK_SIZE = 8192;

    private final String host;
    private final int port;
    private final int timeoutMs;

    public ClamAvScanAdapter(@Value("${app.clamav.host:localhost}") String host,
                             @Value("${app.clamav.port:3310}") int port,
                             @Value("${app.clamav.timeout-ms:10000}") int timeoutMs) {
        this.host = host;
        this.port = port;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public ScanResult scan(byte[] data) {
        if (data == null || data.length == 0) {
            return new ScanResult(Status.ERROR, "empty-content");
        }
        return scan(new java.io.ByteArrayInputStream(data));
    }

    @Override
    public ScanResult scan(InputStream data) {
        if (data == null) {
            return new ScanResult(Status.ERROR, "empty-content");
        }
        try (Socket socket = new Socket()) {
            socket.setSoTimeout(timeoutMs);
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(socket.getInputStream());

            out.write(INSTREAM_COMMAND.getBytes(StandardCharsets.US_ASCII));
            byte[] chunk = new byte[CHUNK_SIZE];
            int length;
            while ((length = data.read(chunk)) > 0) {
                out.writeInt(length);
                out.write(chunk, 0, length);
            }
            data.close();
            out.writeInt(0); // zero-length chunk: kết thúc stream
            out.flush();

            // clamd trả answer raw bytes kết thúc \0 (không phải DataUTF).
            String answer = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\0", "").trim();
            if (answer.isBlank()) {
                return new ScanResult(Status.ERROR, "empty-answer");
            }
            return parse(answer);
        } catch (SocketTimeoutException e) {
            log.warn("ClamAV scan timeout ({}ms) — host={} port={}", timeoutMs, host, port);
            return new ScanResult(Status.ERROR, "timeout");
        } catch (IOException e) {
            log.warn("ClamAV scan lỗi kết nối — host={} port={}: {}", host, port, e.getMessage());
            return new ScanResult(Status.ERROR, "connection");
        }
    }

    /** clamd trả "stream: OK" hoặc "stream: <signature> FOUND". */
    private ScanResult parse(String answer) {
        if (answer.contains("OK")) {
            return new ScanResult(Status.CLEAN, null);
        }
        int foundIdx = answer.indexOf("FOUND");
        if (foundIdx > 0) {
            String signature = answer.substring(0, foundIdx).trim();
            log.warn("ClamAV phát hiện mã độc: {}", answer);
            return new ScanResult(Status.INFECTED, signature);
        }
        return new ScanResult(Status.ERROR, answer);
    }
}
