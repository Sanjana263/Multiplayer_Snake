import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Authoritative game server. Runs the game loop, moves both snakes, checks
 * collisions / food / timer, and broadcasts the GameState to both clients.
 * Clients only send direction keys (UP, DOWN, LEFT, RIGHT) and RESTART.
 */
public class GameServer {
    public static final int PORT = 5555;
    private static final int TICK_MS = 130;
    private static final int GAME_SECONDS = 60;
    private static final int COUNTDOWN_MS = 3000;

    private ServerSocket serverSocket;
    private ScheduledExecutorService loop;
    private volatile boolean running = false;

    private final PlayerConn[] players = new PlayerConn[2];
    private final GameState state = new GameState();
    private final Random rnd = new Random();

    private int[] dir1 = {1, 0}, dir2 = {-1, 0};     // direction currently applied
    private int[] next1 = {1, 0}, next2 = {-1, 0};   // direction requested by player
    private int countdownMs, msAccum;

    // ------------------------------------------------------------------ start / stop
    public void start() throws IOException {
        serverSocket = new ServerSocket(PORT);   // throws BindException if port is busy
        running = true;
        state.message = "Waiting for opponent to join...";

        Thread acceptor = new Thread(this::acceptLoop, "server-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();

        loop = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "server-loop");
            t.setDaemon(true);
            return t;
        });
        loop.scheduleAtFixedRate(this::tick, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
    }

    public void stop() {
        running = false;
        if (loop != null) loop.shutdownNow();
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) { }
        PlayerConn[] copy;
        synchronized (this) { copy = players.clone(); }
        for (PlayerConn p : copy) if (p != null) p.close();
    }

    // ------------------------------------------------------------------ connections
    private void acceptLoop() {
        while (running) {
            try {
                Socket s = serverSocket.accept();
                s.setTcpNoDelay(true);
                PlayerConn pc = new PlayerConn(s);
                if (!register(pc)) pc.close();   // server already full
            } catch (IOException e) {
                if (running) System.err.println("Accept error: " + e.getMessage());
            }
        }
    }

    private synchronized boolean register(PlayerConn pc) {
        int slot = players[0] == null ? 0 : (players[1] == null ? 1 : -1);
        if (slot < 0) return false;
        pc.id = slot + 1;
        players[slot] = pc;
        try {
            pc.sendId();
        } catch (IOException e) {
            players[slot] = null;
            return false;
        }
        Thread t = new Thread(() -> readLoop(pc), "server-reader-" + pc.id);
        t.setDaemon(true);
        t.start();

        if (players[0] != null && players[1] != null && state.status.equals("WAITING")) {
            startRound();
        } else {
            broadcast();
        }
        return true;
    }

    private void readLoop(PlayerConn pc) {
        try {
            while (true) {
                handleCommand(pc.id, pc.in.readUTF());
            }
        } catch (IOException e) {
            // connection closed or broken -> handled below
        } finally {
            onDisconnect(pc);
        }
    }

    private synchronized void onDisconnect(PlayerConn pc) {
        pc.close();
        if (pc.id < 1 || players[pc.id - 1] != pc) return;
        players[pc.id - 1] = null;

        if (state.status.equals("RUNNING") || state.status.equals("COUNTDOWN")) {
            state.status = "OVER";
            state.winner = (pc.id == 1) ? 2 : 1;
            state.message = "Player " + pc.id + " disconnected";
        } else {
            state.status = "WAITING";
            state.winner = -1;
            state.message = "Opponent left. Waiting for a new player...";
            state.snake1.clear();
            state.snake2.clear();
        }
        broadcast();
    }

    // ------------------------------------------------------------------ input
    private synchronized void handleCommand(int id, String cmd) {
        int[] d;
        switch (cmd) {
            case "UP":    d = new int[]{0, -1}; break;
            case "DOWN":  d = new int[]{0, 1};  break;
            case "LEFT":  d = new int[]{-1, 0}; break;
            case "RIGHT": d = new int[]{1, 0};  break;
            case "RESTART":
                if (state.status.equals("OVER") && players[0] != null && players[1] != null) {
                    startRound();
                }
                return;
            default:
                return;
        }
        if (id == 1) next1 = d; else next2 = d;
    }

    // ------------------------------------------------------------------ game logic
    private void startRound() {
        state.snake1.clear();
        state.snake2.clear();
        for (int i = 0; i < 3; i++) {
            state.snake1.add(new int[]{5 - i, 5});
            state.snake2.add(new int[]{GameState.COLS - 6 + i, GameState.ROWS - 6});
        }
        dir1 = new int[]{1, 0};  next1 = new int[]{1, 0};
        dir2 = new int[]{-1, 0}; next2 = new int[]{-1, 0};
        state.score1 = 0;
        state.score2 = 0;
        state.timeLeft = GAME_SECONDS;
        state.winner = -1;
        state.message = "";
        state.status = "COUNTDOWN";
        state.countdown = 3;
        countdownMs = COUNTDOWN_MS;
        msAccum = 0;
        placeFood();
        broadcast();
    }

    private synchronized void tick() {
        try {
            if (state.status.equals("COUNTDOWN")) {
                countdownMs -= TICK_MS;
                state.countdown = Math.max(1, (countdownMs + 999) / 1000);
                if (countdownMs <= 0) {
                    state.status = "RUNNING";
                    msAccum = 0;
                }
                broadcast();
            } else if (state.status.equals("RUNNING")) {
                step();
                broadcast();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void step() {
        // game timer
        msAccum += TICK_MS;
        if (msAccum >= 1000) {
            msAccum -= 1000;
            state.timeLeft--;
        }

        dir1 = pick(dir1, next1);
        dir2 = pick(dir2, next2);

        int[] head1 = state.snake1.get(0);
        int[] head2 = state.snake2.get(0);
        int[] h1 = {head1[0] + dir1[0], head1[1] + dir1[1]};
        int[] h2 = {head2[0] + dir2[0], head2[1] + dir2[1]};

        boolean eat1 = h1[0] == state.foodX && h1[1] == state.foodY;
        boolean eat2 = h2[0] == state.foodX && h2[1] == state.foodY;
        boolean headOn = h1[0] == h2[0] && h1[1] == h2[1];

        // A snake's tail cell is free this tick unless that snake is eating
        boolean dead1 = outside(h1) || hits(h1, state.snake1, !eat1) || hits(h1, state.snake2, !eat2) || headOn;
        boolean dead2 = outside(h2) || hits(h2, state.snake2, !eat2) || hits(h2, state.snake1, !eat1) || headOn;

        if (!dead1) {
            state.snake1.add(0, h1);
            if (eat1) state.score1 += 10; else state.snake1.remove(state.snake1.size() - 1);
        }
        if (!dead2) {
            state.snake2.add(0, h2);
            if (eat2) state.score2 += 10; else state.snake2.remove(state.snake2.size() - 1);
        }
        if ((eat1 && !dead1) || (eat2 && !dead2)) placeFood();

        if (dead1 || dead2) {
            state.status = "OVER";
            if (dead1 && dead2) {
                state.message = "Both snakes crashed";
                state.winner = winnerByScore();
            } else if (dead1) {
                state.message = "Green snake crashed";
                state.winner = 2;
            } else {
                state.message = "Orange snake crashed";
                state.winner = 1;
            }
        } else if (state.timeLeft <= 0) {
            state.timeLeft = 0;
            state.status = "OVER";
            state.message = "Time is up";
            state.winner = winnerByScore();
        }
    }

    private int winnerByScore() {
        if (state.score1 > state.score2) return 1;
        if (state.score2 > state.score1) return 2;
        return 0;
    }

    /** Ignore a request to turn 180 degrees (snake cannot reverse into itself). */
    private int[] pick(int[] current, int[] requested) {
        if (requested[0] == -current[0] && requested[1] == -current[1]) return current;
        return requested;
    }

    private boolean outside(int[] p) {
        return p[0] < 0 || p[1] < 0 || p[0] >= GameState.COLS || p[1] >= GameState.ROWS;
    }

    private boolean hits(int[] p, List<int[]> snake, boolean tailIsFree) {
        int end = snake.size() - (tailIsFree ? 1 : 0);
        for (int i = 0; i < end; i++) {
            int[] c = snake.get(i);
            if (c[0] == p[0] && c[1] == p[1]) return true;
        }
        return false;
    }

    private void placeFood() {
        while (true) {
            int x = rnd.nextInt(GameState.COLS);
            int y = rnd.nextInt(GameState.ROWS);
            if (!hits(new int[]{x, y}, state.snake1, false) && !hits(new int[]{x, y}, state.snake2, false)) {
                state.foodX = x;
                state.foodY = y;
                return;
            }
        }
    }

    private void broadcast() {
        for (PlayerConn p : players) {
            if (p == null) continue;
            try {
                p.send(state);
            } catch (IOException e) {
                p.close();   // reader thread will notice and clean up
            }
        }
    }

    // ------------------------------------------------------------------ one connected player
    private static class PlayerConn {
        final Socket socket;
        final ObjectOutputStream out;   // server -> client: serialized GameState
        final DataInputStream in;       // client -> server: text commands
        int id;

        PlayerConn(Socket s) throws IOException {
            socket = s;
            out = new ObjectOutputStream(new BufferedOutputStream(s.getOutputStream()));
            out.flush();
            in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
        }

        void sendId() throws IOException {
            out.writeInt(id);
            out.flush();
        }

        void send(GameState st) throws IOException {
            out.reset();            // forget old object so the new snapshot is re-sent in full
            out.writeObject(st);
            out.flush();
        }

        void close() {
            try { socket.close(); } catch (IOException ignored) { }
        }
    }
}
