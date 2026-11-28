import java.io.*;
import java.net.*;

/** Network side of the player: connects to the server, sends keys, receives GameState. */
public class GameClient {

    public interface Listener {
        void onState(GameState state);
        void onDisconnected(String reason);
    }

    private final Listener listener;
    private Socket socket;
    private DataOutputStream out;
    private ObjectInputStream in;
    private int playerId;
    private volatile boolean closed = false;

    public GameClient(Listener listener) {
        this.listener = listener;
    }

    public int getPlayerId() {
        return playerId;
    }

    public void connect(String host, int port) throws IOException {
        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), 4000);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(5000);   // only while doing the handshake
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            in = new ObjectInputStream(new BufferedInputStream(socket.getInputStream()));
            playerId = in.readInt();     // server tells us if we are player 1 or 2
            socket.setSoTimeout(0);
        } catch (IOException e) {
            close();
            throw e;
        }
        Thread t = new Thread(this::readLoop, "client-reader");
        t.setDaemon(true);
        t.start();
    }

    private void readLoop() {
        try {
            while (!closed) {
                Object o = in.readObject();
                if (o instanceof GameState) listener.onState((GameState) o);
            }
        } catch (Exception e) {
            if (!closed) listener.onDisconnected("Connection to the host was lost.");
        }
    }

    public synchronized void send(String command) {
        if (closed) return;
        try {
            out.writeUTF(command);
            out.flush();
        } catch (IOException e) {
            // the reader thread will report the broken connection
        }
    }

    public void close() {
        closed = true;
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }
}
