import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Complete state of one game. The server owns the real copy and sends a
 * serialized snapshot of it to both players on every tick.
 */
public class GameState implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final int COLS = 30;
    public static final int ROWS = 20;

    // Index 0 of each list is the snake's head
    public final List<int[]> snake1 = new ArrayList<>();
    public final List<int[]> snake2 = new ArrayList<>();

    public int foodX, foodY;
    public int score1, score2;
    public int timeLeft;          // seconds
    public int countdown;         // 3,2,1 before the round starts
    public int winner = -1;       // -1 = not decided, 0 = draw, 1 or 2 = winner
    public String status = "WAITING";   // WAITING, COUNTDOWN, RUNNING, OVER
    public String message = "";
}
