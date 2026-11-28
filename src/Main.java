import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.BindException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Enumeration;

/** SnakeDuel - LAN Multiplayer Snake. Menu + game screens, host/join logic. */
public class Main {
    private static final String APP_NAME = "SnakeDuel";

    private JFrame frame;
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);
    private final GamePanel gamePanel = new GamePanel();
    private JButton restartBtn;
    private Image logo;

    private GameServer server;   // only set on the computer that hosts
    private GameClient client;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Main().show());
    }

    // ------------------------------------------------------------------ UI
    private void show() {
        java.net.URL u = Main.class.getResource("/logo.png");
        if (u != null) logo = new ImageIcon(u).getImage();

        frame = new JFrame(APP_NAME + " - LAN Multiplayer Snake");
        if (logo != null) frame.setIconImage(logo);

        root.add(buildMenu(), "menu");
        root.add(buildGameScreen(), "game");
        frame.setContentPane(root);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) { leaveGame(false); }
        });
        frame.pack();
        frame.setResizable(false);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private JPanel buildMenu() {
        JPanel p = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g;
                g2.setPaint(new GradientPaint(0, 0, new Color(0x0B1626), 0, getHeight(), new Color(0x1B3A5C)));
                g2.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        p.setPreferredSize(new Dimension(GameState.COLS * GamePanel.CELL, GameState.ROWS * GamePanel.CELL + GamePanel.HUD));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = GridBagConstraints.RELATIVE;
        c.insets = new Insets(6, 0, 6, 0);

        if (logo != null) {
            JLabel l = new JLabel(new ImageIcon(logo.getScaledInstance(130, 130, Image.SCALE_SMOOTH)));
            c.insets = new Insets(0, 0, 10, 0);
            p.add(l, c);
        }
        JLabel title = new JLabel(APP_NAME);
        title.setFont(new Font("SansSerif", Font.BOLD, 46));
        title.setForeground(new Color(0x2ECC71));
        c.insets = new Insets(0, 0, 0, 0);
        p.add(title, c);

        JLabel sub = new JLabel("LAN Multiplayer Snake");
        sub.setFont(new Font("SansSerif", Font.PLAIN, 18));
        sub.setForeground(new Color(0xF39C12));
        c.insets = new Insets(0, 0, 24, 0);
        p.add(sub, c);

        c.insets = new Insets(7, 0, 7, 0);
        p.add(makeButton("Host Game", new Color(0x27AE60), e -> hostGame()), c);
        p.add(makeButton("Join Game", new Color(0x2980B9), e -> joinGame()), c);
        p.add(makeButton("Exit", new Color(0x7F8C8D), e -> { leaveGame(false); System.exit(0); }), c);
        return p;
    }

    private JPanel buildGameScreen() {
        JPanel p = new JPanel(new BorderLayout());
        p.add(gamePanel, BorderLayout.CENTER);

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 8));
        bar.setBackground(new Color(0x0A1220));
        restartBtn = makeButton("Restart", new Color(0x27AE60), e -> {
            if (client != null) client.send("RESTART");
            gamePanel.requestFocusInWindow();
        });
        restartBtn.setPreferredSize(new Dimension(130, 34));
        restartBtn.setEnabled(false);
        JButton leave = makeButton("Leave Game", new Color(0xC0392B), e -> leaveGame(true));
        leave.setPreferredSize(new Dimension(150, 34));
        JLabel hint = new JLabel("Move: Arrow keys / W A S D");
        hint.setForeground(new Color(0xB0BEC5));
        bar.add(restartBtn);
        bar.add(leave);
        bar.add(hint);
        p.add(bar, BorderLayout.SOUTH);
        return p;
    }

    private JButton makeButton(String text, Color bg, java.awt.event.ActionListener action) {
        JButton b = new JButton(text);
        b.setFont(new Font("SansSerif", Font.BOLD, 16));
        b.setForeground(Color.WHITE);
        b.setBackground(bg);
        b.setFocusable(false);          // keep keyboard focus on the game panel
        b.setPreferredSize(new Dimension(230, 46));
        b.addActionListener(action);
        return b;
    }

    // ------------------------------------------------------------------ host / join
    private void hostGame() {
        try {
            server = new GameServer();
            server.start();
        } catch (BindException e) {
            server = null;
            error("Port " + GameServer.PORT + " is already in use.\nClose any other SnakeDuel window that is hosting and try again.");
            return;
        } catch (Exception e) {
            server = null;
            error("Could not start the server:\n" + e.getMessage());
            return;
        }
        JOptionPane.showMessageDialog(frame,
                "Game hosted successfully!\n\nTell your friend to click \"Join Game\" and enter one of these IP addresses:\n\n"
                        + localAddresses() + "\nPort: " + GameServer.PORT
                        + "\n\n(Both computers must be on the same WiFi / network.)",
                "Hosting", JOptionPane.INFORMATION_MESSAGE);
        connectTo("localhost");
    }

    private void joinGame() {
        String ip = JOptionPane.showInputDialog(frame,
                "Enter the host's IP address:\n(use 127.0.0.1 to test on this same computer)",
                "Join Game", JOptionPane.QUESTION_MESSAGE);
        if (ip == null) return;
        ip = ip.trim();
        if (ip.isEmpty()) {
            error("Please enter an IP address.");
            return;
        }
        connectTo(ip);
    }

    private void connectTo(String host) {
        final GameClient c = new GameClient(new GameClient.Listener() {
            @Override
            public void onState(GameState s) {
                SwingUtilities.invokeLater(() -> {
                    gamePanel.setState(s);
                    restartBtn.setEnabled("OVER".equals(s.status));
                });
            }

            @Override
            public void onDisconnected(String reason) {
                SwingUtilities.invokeLater(() -> {
                    if (client == null) return;
                    error(reason);
                    leaveGame(true);
                });
            }
        });

        new Thread(() -> {
            try {
                c.connect(host, GameServer.PORT);
                SwingUtilities.invokeLater(() -> enterGame(c));
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    error("Could not connect to " + host + ":" + GameServer.PORT + "\n\n"
                            + "Check that:\n- the host has clicked \"Host Game\"\n- the IP address is correct\n"
                            + "- both computers are on the same network\n- Windows Firewall allows Java / " + APP_NAME
                            + "\n\nDetails: " + e.getMessage());
                    if (server != null) { server.stop(); server = null; }
                });
            }
        }, "connector").start();
    }

    private void enterGame(GameClient c) {
        client = c;
        gamePanel.setClient(c);
        restartBtn.setEnabled(false);
        cards.show(root, "game");
        gamePanel.requestFocusInWindow();
    }

    private void leaveGame(boolean backToMenu) {
        if (client != null) { client.close(); client = null; }
        if (server != null) { server.stop(); server = null; }
        gamePanel.setClient(null);
        if (backToMenu) cards.show(root, "menu");
    }

    // ------------------------------------------------------------------ helpers
    private void error(String msg) {
        JOptionPane.showMessageDialog(frame, msg, APP_NAME, JOptionPane.ERROR_MESSAGE);
    }

    private String localAddresses() {
        StringBuilder sb = new StringBuilder();
        try {
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                NetworkInterface nic = nics.nextElement();
                if (!nic.isUp() || nic.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nic.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (a instanceof Inet4Address) {
                        sb.append("   ").append(a.getHostAddress()).append("   (").append(nic.getDisplayName()).append(")\n");
                    }
                }
            }
        } catch (Exception ignored) { }
        return sb.length() == 0 ? "   (could not detect - run ipconfig)\n" : sb.toString();
    }
}
