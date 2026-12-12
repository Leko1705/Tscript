package com.tscript.runtime.tni.natfuncs.std.net;

import com.tscript.runtime.tni.Environment;
import com.tscript.runtime.tni.NativeClass;
import com.tscript.runtime.tni.NativeModule;
import com.tscript.runtime.tni.NativeObject;
import com.tscript.runtime.tni.NativeRegistry;
import com.tscript.runtime.tni.natfuncs.std.HostFunction;
import com.tscript.runtime.typing.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The natives of the module {@code net} (net.tscript of the tdk): the native classes
 * {@code Listener} (waits for connections on a port) and {@code Socket} (a TCP connection that
 * sends and receives text). Servers, clients and requests are written in Tscript.
 */
public final class NetNatives implements NativeModule {

    private static final String MODULE = "net";

    @Override
    public String module() {
        return MODULE;
    }

    @Override
    public void register(NativeRegistry registry) {
        registry.nativeClass(new NativeClass() {
            @Override
            public String getName() {
                return "Listener";
            }

            @Override
            public NativeObject construct(Environment env, List<TObject> arguments) {
                try {
                    int port = HostFunction.integer(arguments, 0, "the port");
                    ServerSocket socket = new ServerSocket();
                    socket.setReuseAddress(true);
                    socket.bind(new InetSocketAddress(port));
                    return new ListenerObject(socket);
                }
                catch (HostFunction.Failure e) {
                    env.reportRuntimeError(MODULE + ".Listener: " + e.getMessage());
                }
                catch (IOException e) {
                    env.reportRuntimeError(MODULE + ".Listener: can not listen on the port: " + HostFunction.describe(e));
                }
                return null;
            }
        });
        registry.nativeClass(new NativeClass() {
            @Override
            public String getName() {
                return "Socket";
            }

            @Override
            public NativeObject construct(Environment env, List<TObject> arguments) {
                try {
                    if (arguments.get(0) instanceof ListenerObject listener) {
                        return new SocketObject(listener.socket.accept());
                    }
                    String host = HostFunction.string(arguments, 0, "the host");
                    int port = HostFunction.integer(arguments, 1, "the port");
                    return new SocketObject(new Socket(host, port));
                }
                catch (HostFunction.Failure e) {
                    env.reportRuntimeError(MODULE + ".Socket: " + e.getMessage());
                }
                catch (IOException e) {
                    env.reportRuntimeError(MODULE + ".Socket: " + HostFunction.describe(e));
                }
                return null;
            }
        });
    }

    /** An instance of {@code Listener}: a server socket. */
    static final class ListenerObject implements NativeObject {

        private final Members members = new Members();
        final ServerSocket socket;

        ListenerObject(ServerSocket socket) {
            this.socket = socket;
            members.defineMethod(new HostFunction(MODULE + ".Listener", "port", (env, args) -> new TInteger(socket.getLocalPort())));
            members.defineMethod(new HostFunction(MODULE + ".Listener", "close", (env, args) -> {
                socket.close();
                return null;
            }));
        }

        @Override
        public Members nativeMembers() {
            return members;
        }
    }

    /** An instance of {@code Socket}: a connection. */
    static final class SocketObject implements NativeObject {

        private final Members members = new Members();
        private final char[] buffer = new char[8192];

        SocketObject(Socket socket) throws IOException {
            OutputStream out = socket.getOutputStream();
            Reader in = new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8);
            members.defineMethod(new HostFunction(MODULE + ".Socket", "send", (env, args) -> {
                out.write(args.get(0).getDisplayName().getBytes(StandardCharsets.UTF_8));
                out.flush();
                return null;
            }));
            members.defineMethod(new HostFunction(MODULE + ".Socket", "finishSending", (env, args) -> {
                socket.shutdownOutput();
                return null;
            }));
            members.defineMethod(new HostFunction(MODULE + ".Socket", "receive", (env, args) -> {
                int count;
                synchronized (buffer) {
                    count = in.read(buffer);
                    return count < 0 ? Null.INSTANCE : new TString(new String(buffer, 0, count));
                }
            }));
            members.defineMethod(new HostFunction(MODULE + ".Socket", "address", (env, args) ->
                    new TString(socket.getInetAddress().getHostAddress())));
            members.defineMethod(new HostFunction(MODULE + ".Socket", "close", (env, args) -> {
                socket.close();
                return null;
            }));
        }

        @Override
        public Members nativeMembers() {
            return members;
        }
    }
}
