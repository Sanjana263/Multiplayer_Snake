import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.List;

/** Draws the board, snakes, food, scores, timer and overlays; sends key presses to the server. */
public class GamePanel extends JPanel {
    static final int CELL = 24;
    static final int HUD = 56;

    private static final Color BG = new Color(0x0F1B2D);
    private static final Color HUD_BG = new Color(0x0A1220);
    private static final Color BOARD = new Color(0x13233A);
    private static final Color GRID = new Color(0x1A2E4A);
    private static final Color P1 = new Color(0x2ECC71), P1_HEAD = new Color(0xB4F7CF);
    private static final Color P2 = new Color(0xF39C12), P2_HEAD = new Color(0xFFDC96);
    private static final Color FOOD = new Color(0xE74C3C);

    private volatile GameState state;
    private GameClient client;

    public GamePanel() {
        setPreferredSize(new Dimension(GameState.COLS * CELL, GameState.ROWS * CELL + HUD));
        setBackground(BG);
        setFocusable(true);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                GameClient c = client;
                if (c == null) return;
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_UP:    case KeyEvent.VK_W: c.send("UP");    break;
                    case KeyEvent.VK_DOWN:  case KeyEvent.VK_S: c.send("DOWN");  break;
                    case KeyEvent.VK_LEFT:  case KeyEvent.VK_A: c.send("LEFT");  break;
                    case KeyEvent.VK_RIGHT: case KeyEvent.VK_D: c.send("RIGHT"); break;
                    default: break;
                }
            }
        });
    }

    public void setClient(GameClient c) {
        this.client = c;
        this.state = null;
        repaint();
    }

    public void setState(GameState s) {
        this.state = s;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        GameState s = state;
        int myId = (client == null) ? 0 : client.getPlayerId();
        int bw = GameState.COLS * CELL;
        int bh = GameState.ROWS * CELL;

        // ---------- HUD (scores + timer)
        g.setColor(HUD_BG);
        g.fillRect(0, 0, bw, HUD);

        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.setColor(P1);
        g.drawString("Green" + (myId == 1 ? " (You)" : "") + ": " + (s == null ? 0 : s.score1), 16, 34);

        String right = "Orange" + (myId == 2 ? " (You)" : "") + ": " + (s == null ? 0 : s.score2);
        g.setColor(P2);
        g.drawString(right, bw - 16 - g.getFontMetrics().stringWidth(right), 34);

        String time = "--:--";
        if (s != null) {
            int t = Math.max(0, s.timeLeft);
            time = String.format("%d:%02d", t / 60, t % 60);
        }
        g.setFont(new Font("SansSerif", Font.BOLD, 26));
        g.setColor(Color.WHITE);
        g.drawString(time, (bw - g.getFontMetrics().stringWidth(time)) / 2, 36);

        // ---------- board
        g.translate(0, HUD);
        g.setColor(BOARD);
        g.fillRect(0, 0, bw, bh);
        g.setColor(GRID);
        for (int x = 0; x <= GameState.COLS; x++) g.drawLine(x * CELL, 0, x * CELL, bh);
        for (int y = 0; y <= GameState.ROWS; y++) g.drawLine(0, y * CELL, bw, y * CELL);

        if (s != null && !s.snake1.isEmpty()) {
            g.setColor(FOOD);
            g.fillOval(s.foodX * CELL + 3, s.foodY * CELL + 3, CELL - 6, CELL - 6);
            drawSnake(g, s.snake1, P1, P1_HEAD);
            drawSnake(g, s.snake2, P2, P2_HEAD);
        }

        // ---------- overlays
        if (s == null) {
            overlay(g, bw, bh);
            centered(g, "Connecting...", 30, Color.WHITE, bh / 2, bw);
        } else if (s.status.equals("WAITING")) {
            overlay(g, bw, bh);
            centered(g, "Waiting for opponent...", 30, Color.WHITE, bh / 2 - 10, bw);
            centered(g, s.message, 16, new Color(0xB0BEC5), bh / 2 + 24, bw);
        } else if (s.status.equals("COUNTDOWN")) {
            overlay(g, bw, bh);
            centered(g, String.valueOf(s.countdown), 90, Color.WHITE, bh / 2 + 20, bw);
            String me = (myId == 1) ? "You are GREEN" : "You are ORANGE";
            centered(g, me + "  -  use Arrow keys or W A S D", 18, myId == 1 ? P1 : P2, bh / 2 + 60, bw);
        } else if (s.status.equals("OVER")) {
            overlay(g, bw, bh);
            String result;
            Color col;
            if (s.winner == 0) { result = "DRAW"; col = Color.WHITE; }
            else if (s.winner == myId) { result = "YOU WIN!"; col = new Color(0x2ECC71); }
            else { result = "YOU LOSE"; col = new Color(0xE74C3C); }
            centered(g, result, 56, col, bh / 2 - 10, bw);
            centered(g, s.message + "   |   Green " + s.score1 + " - " + s.score2 + " Orange",
                    18, Color.WHITE, bh / 2 + 28, bw);
            centered(g, "Click Restart to play again", 16, new Color(0xB0BEC5), bh / 2 + 58, bw);
        }
        g.dispose();
    }

    private void drawSnake(Graphics2D g, List<int[]> snake, Color body, Color head) {
        for (int i = snake.size() - 1; i >= 0; i--) {
            int[] c = snake.get(i);
            g.setColor(i == 0 ? head : body);
            g.fillRoundRect(c[0] * CELL + 1, c[1] * CELL + 1, CELL - 2, CELL - 2, 8, 8);
        }
    }

    private void overlay(Graphics2D g, int w, int h) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, 0, w, h);
    }

    private void centered(Graphics2D g, String text, int size, Color color, int y, int width) {
        g.setFont(new Font("SansSerif", Font.BOLD, size));
        g.setColor(color);
        g.drawString(text, (width - g.getFontMetrics().stringWidth(text)) / 2, y);
    }
}
