// SPDX-License-Identifier: GPL-3.0-only
package dev.local.hongguotv.legacy;

import com.hgtv.star.core.RemoteVideo;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exposes a single prepared MP4 to Android's own player through the loopback interface. */
final class VideoPipe implements Closeable {
    private static final Pattern BYTE_RANGE = Pattern.compile("bytes=(\\d+)-(\\d*)");
    private static final int MAX_CONNECTIONS = 4;
    private final ServerSocket listener;
    private final RemoteVideo video;
    private final Set<Socket> sockets = new HashSet<Socket>();
    private final String path = "/" + UUID.randomUUID().toString() + ".mp4";
    private boolean closed;

    VideoPipe(RemoteVideo video) throws IOException {
        this.video = video;
        listener = new ServerSocket(0, MAX_CONNECTIONS, InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(this::listen, "short-video-loopback");
        thread.setDaemon(true);
        thread.start();
    }

    String url() { return "http://127.0.0.1:" + listener.getLocalPort() + path; }

    private void listen() {
        while (!listener.isClosed()) {
            try {
                Socket socket = listener.accept();
                synchronized (sockets) {
                    if (closed || sockets.size() >= MAX_CONNECTIONS) { socket.close(); continue; }
                    sockets.add(socket);
                }
                Thread worker = new Thread(() -> serve(socket), "short-video-range");
                worker.setDaemon(true);
                worker.start();
            } catch (IOException ended) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try {
            socket.setSoTimeout(5000);
            InputStream input = new BufferedInputStream(socket.getInputStream());
            OutputStream output = new BufferedOutputStream(socket.getOutputStream(), 32768);
            String[] request = line(input).split(" ", 3);
            if (request.length != 3 || !path.equals(request[1])) { reply(output, "404 Not Found", ""); return; }
            boolean head = "HEAD".equals(request[0]);
            if (!head && !"GET".equals(request[0])) { reply(output, "405 Method Not Allowed", ""); return; }
            String range = "";
            for (int i = 0; ; i++) {
                if (i >= 32) { reply(output, "400 Bad Request", ""); return; }
                String field = line(input);
                if (field.length() == 0) break;
                if (field.toLowerCase(Locale.US).startsWith("range:")) range = field.substring(6).trim();
            }
            long total = video.getTotal(), start = 0, end = total - 1;
            if (range.length() != 0) {
                Matcher match = BYTE_RANGE.matcher(range);
                if (match.matches()) {
                    start = Long.parseLong(match.group(1));
                    if (match.group(2).length() > 0) end = Math.min(end, Long.parseLong(match.group(2)));
                }
                if (!match.matches() || start >= total || end < start) {
                    reply(output, "416 Range Not Satisfiable", "Content-Range: bytes */" + total + "\r\n");
                    return;
                }
            }
            String headers = "Content-Type: video/mp4\r\nAccept-Ranges: bytes\r\nContent-Length: " + (end - start + 1) + "\r\n";
            if (range.length() != 0) headers += "Content-Range: bytes " + start + "-" + end + "/" + total + "\r\n";
            reply(output, range.length() == 0 ? "200 OK" : "206 Partial Content", headers);
            if (!head) {
                for (long position = start; position <= end; ) {
                    byte[] data = video.read(position, (int) Math.min(262144, end - position + 1));
                    if (data.length == 0) break;
                    output.write(data);
                    output.flush();
                    position += data.length;
                }
            }
        } catch (IOException disconnected) {
            // Stagefright closes a request when it replaces a playback range.
        } catch (NumberFormatException invalidRange) {
            // Ignore invalid local requests.
        } finally {
            synchronized (sockets) { sockets.remove(socket); }
            try { socket.close(); } catch (IOException ignored) { }
        }
    }

    private static String line(InputStream input) throws IOException {
        StringBuilder result = new StringBuilder();
        for (int next; (next = input.read()) >= 0; ) {
            if (next == '\n') return result.toString();
            if (result.length() == 4096) throw new IOException("请求头过长");
            if (next != '\r') result.append((char) next);
        }
        throw new IOException("连接已关闭");
    }

    private static void reply(OutputStream output, String status, String headers) throws IOException {
        output.write(("HTTP/1.1 " + status + "\r\nConnection: close\r\n" + headers + "\r\n").getBytes("US-ASCII"));
        output.flush();
    }

    @Override public void close() {
        synchronized (sockets) {
            closed = true;
            try { listener.close(); } catch (IOException ignored) { }
            for (Socket socket : new ArrayList<Socket>(sockets)) {
                try { socket.close(); } catch (IOException ignored) { }
            }
        }
        video.close();
    }
}
