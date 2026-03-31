package org.example;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URL;
import java.util.HashMap;
import java.io.InputStream;

import java.net.URLConnection;

public class Main {

    private JFrame frame;
    private JPanel boardPanel;
    private JButton[][] squares = new JButton[8][8];
    private JLabel statusLabel;

    private HashMap<Character, ImageIcon> pieceIcons = new HashMap<>();
    private HashMap<String, ImageIcon> weaponIcons = new HashMap<>();

    private int whiteTimeLeft = 300;
    private int blackTimeLeft = 300;
    private javax.swing.Timer chessTimer;
    private JButton whiteTimeBtn;
    private JButton blackTimeBtn;

    private boolean isWhiteTurn = true;
    private int selectedRow = -1;
    private int selectedCol = -1;
    private boolean isAnimating = false;

    class AnimationPanel extends JPanel {
        volatile boolean active = false;
        volatile String animType = "";
        volatile int x1, y1, x2, y2;
        volatile Image img;
        volatile double progress = 0;

        public AnimationPanel() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (!active) return;
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            if ("laser".equals(animType)) {
                g2.setStroke(new BasicStroke(15, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(new Color(0, 255, 255, 200));
                g2.drawLine(x1, y1, x2, y2);
                g2.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Color.WHITE);
                g2.drawLine(x1, y1, x2, y2);

                int r = (int)(progress * 40);
                g2.setColor(new Color(255, 0, 0, 150));
                g2.fillOval(x2 - r, y2 - r, r*2, r*2);
            } else if ("glow".equals(animType)) {
                int cx = x1;
                int cy = y1;
                double pulse = Math.sin(progress * Math.PI); // goes 0 to 1 to 0
                int r = (int)(pulse * 45) + 20;

                int alpha = (int)(pulse * 150);
                if (alpha > 255) alpha = 255;
                if (alpha < 0) alpha = 0;

                g2.setColor(new Color(255, 215, 0, alpha)); // Golden glow
                g2.fillOval(cx - r, cy - r, r*2, r*2);

                g2.setColor(new Color(255, 255, 255, alpha)); // White center
                g2.fillOval(cx - r/2, cy - r/2, r, r);
            } else if (img != null) {
                int curX = (int) (x1 + (x2 - x1) * progress);
                int curY = (int) (y1 + (y2 - y1) * progress);

                double rotation = 0;
                if ("boomerang".equals(animType)) {
                    rotation = progress * Math.PI * 12;
                } else if ("spear".equals(animType) || "sword".equals(animType)) {
                    rotation = Math.atan2(y2 - y1, x2 - x1) + Math.PI / 4;
                }

                g2.translate(curX, curY);
                g2.rotate(rotation);
                g2.drawImage(img, -img.getWidth(null)/2, -img.getHeight(null)/2, null);
                g2.rotate(-rotation);
                g2.translate(-curX, -curY);
            }
        }
    }
    private AnimationPanel animOverlay;

    // The Board State. Uppercase = White, Lowercase = Black
    private char[][] board = {
            { 'r', 'n', 'b', 'q', 'k', 'b', 'n', 'r' },
            { 'p', 'p', 'p', 'p', 'p', 'p', 'p', 'p' },
            { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
            { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
            { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
            { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
            { 'P', 'P', 'P', 'P', 'P', 'P', 'P', 'P' },
            { 'R', 'N', 'B', 'Q', 'K', 'B', 'N', 'R' }
    };

    private final Color LIGHT_SQUARE = new Color(240, 217, 181);
    private final Color DARK_SQUARE = new Color(181, 136, 99);
    private final Color HIGHLIGHT = new Color(255, 253, 150);
    private final Color POSSIBLE_MOVE = new Color(150, 200, 150);

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new Main().startGame();
        });
    }

    public void startGame() {
        frame = new JFrame("Strict Referee Kids Chess");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(800, 850);
        frame.setLayout(new BorderLayout());

        chessTimer = new javax.swing.Timer(1000, e -> {
            if (isWhiteTurn) {
                if (whiteTimeLeft > 0)
                    whiteTimeLeft--;
                if (whiteTimeLeft <= 0)
                    handleTimeOut("White");
            } else {
                if (blackTimeLeft > 0)
                    blackTimeLeft--;
                if (blackTimeLeft <= 0)
                    handleTimeOut("Black");
            }
            updateTimerDisplay();
        });

        statusLabel = new JLabel("Downloading transparent PNGs from Wikipedia...", SwingConstants.CENTER);
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 24));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        frame.add(statusLabel, BorderLayout.NORTH);

        animOverlay = new AnimationPanel();
        frame.setGlassPane(animOverlay);
        animOverlay.setVisible(true);

        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        new Thread(() -> {
            loadImages(); // Downloads the actual PNGs from the category you asked for

            SwingUtilities.invokeLater(() -> {
                buildBoardUI();
                statusLabel.setText("White's Turn! Click a piece.");
                statusLabel.setForeground(Color.BLUE);
                updateBoardDisplay();
            });
        }).start();
    }

    private void loadImages() {
        System.out.println("Checking for high-quality piece images...");

        // This targets the exact transparent PNG files from the Wikipedia category you
        // wanted!
        String baseUrl = "https://commons.wikimedia.org/wiki/Special:FilePath/";

        String[][] pieceUrls = {
                { "K", "Chess_klt60.png" },
                { "Q", "Chess_qlt60.png" },
                { "R", "Chess_rlt60.png" },
                { "B", "Chess_blt60.png" },
                { "N", "Chess_nlt60.png" },
                { "P", "Chess_plt60.png" },

                { "k", "Chess_kdt60.png" },
                { "q", "Chess_qdt60.png" },
                { "r", "Chess_rdt60.png" },
                { "b", "Chess_bdt60.png" },
                { "n", "Chess_ndt60.png" },
                { "p", "Chess_pdt60.png" }
        };

        try {
            File cacheDir = new File("chess_cache");
            if (!cacheDir.exists())
                cacheDir.mkdir();

            for (String[] pu : pieceUrls) {
                char p = pu[0].charAt(0);
                String urlEnd = pu[1];

                // Fix for Windows Case-Insensitivity:
                // We name them "piece_white_k.png" instead of just "piece_k.png"
                String safeFileName = Character.isUpperCase(p) ? "white_" : "black_";
                safeFileName += Character.toLowerCase(p);

                File cacheFile = new File(cacheDir, "piece_" + safeFileName + ".png");
                BufferedImage img = null;

                if (cacheFile.exists() && cacheFile.length() > 0) {
                    img = ImageIO.read(cacheFile);
                }

                if (img == null) {
                    System.out.println("Downloading from Wikipedia: " + urlEnd);
                    URLConnection conn = new URL(baseUrl + urlEnd).openConnection();
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)");

                    try (InputStream in = conn.getInputStream()) {
                        img = ImageIO.read(in);
                    }

                    if (img != null) {
                        ImageIO.write(img, "png", cacheFile);
                    }
                }

                if (img != null) {
                    Image scaled = img.getScaledInstance(75, 75, Image.SCALE_SMOOTH);
                    pieceIcons.put(p, new ImageIcon(scaled));
                }
            }
            System.out.println("Images loaded successfully!");
        } catch (Exception e) {
            System.out.println("Error Loading Images: " + e.getMessage());
        }

        System.out.println("Downloading weapon assets...");
        String openSourceBase = "https://cdn.jsdelivr.net/gh/twitter/twemoji@14.0.2/assets/72x72/";
        String[][] weaponUrls = {
                { "spear", "1f531.png" }, // Trident
                { "boomerang", "1fa83.png" }, // Boomerang
                { "sword", "1f5e1.png" } // Dagger / Sword
        };
        for (String[] wu : weaponUrls) {
            String name = wu[0];
            String urlEnd = wu[1];
            try {
                File cacheDir = new File("chess_cache");
                File cached = new File(cacheDir, name + ".png");
                if (!cached.exists()) {
                    URL url = new URL(openSourceBase + urlEnd);
                    URLConnection conn = url.openConnection();
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    try (InputStream in = conn.getInputStream();
                         java.io.FileOutputStream out = new java.io.FileOutputStream(cached)) {
                        byte[] buffer = new byte[4096];
                        int bytesRead;
                        while ((bytesRead = in.read(buffer)) != -1) {
                            out.write(buffer, 0, bytesRead);
                        }
                    }
                }
                BufferedImage img = ImageIO.read(cached);
                Image scaled = img.getScaledInstance(50, 50, Image.SCALE_SMOOTH);
                weaponIcons.put(name, new ImageIcon(scaled));
            } catch (Exception e) {}
        }
    }

    private void buildBoardUI() {
        boardPanel = new JPanel();
        boardPanel.setLayout(new GridLayout(8, 8));

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                JButton btn = new JButton();
                btn.setFocusPainted(false);
                btn.setBorderPainted(false);
                btn.setOpaque(true);

                final int row = r;
                final int col = c;
                btn.addActionListener(e -> handleSquareClick(row, col));

                squares[r][c] = btn;
                boardPanel.add(btn);
            }
        }

        frame.add(boardPanel, BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new GridLayout(1, 3));

        whiteTimeBtn = new JButton("White: 5:00");
        whiteTimeBtn.setFont(new Font("SansSerif", Font.BOLD, 20));
        whiteTimeBtn.setBackground(new Color(230, 230, 230));
        whiteTimeBtn.addActionListener(e -> startTimerIfNeeded());

        JButton resetBtn = new JButton("Restart Game!");
        resetBtn.setFont(new Font("SansSerif", Font.BOLD, 20));
        resetBtn.addActionListener(e -> resetGame());

        blackTimeBtn = new JButton("Black: 5:00");
        blackTimeBtn.setFont(new Font("SansSerif", Font.BOLD, 20));
        blackTimeBtn.setBackground(Color.BLACK);
        blackTimeBtn.setForeground(Color.RED);
        blackTimeBtn.addActionListener(e -> startTimerIfNeeded());

        bottomPanel.add(whiteTimeBtn);
        bottomPanel.add(resetBtn);
        bottomPanel.add(blackTimeBtn);

        frame.add(bottomPanel, BorderLayout.SOUTH);

        frame.revalidate();
        frame.repaint();
    }

    // ============================================
    // Game Logic
    // ============================================

    private void handleSquareClick(int r, int c) {
        if (isAnimating) return;

        char clickedPiece = board[r][c];

        if (selectedRow == -1 && selectedCol == -1) {
            if (clickedPiece != ' ') {
                boolean isWhitePiece = Character.isUpperCase(clickedPiece);
                if (isWhiteTurn == isWhitePiece) {
                    selectedRow = r;
                    selectedCol = c;
                    updateBoardDisplay();
                }
            }
        } else {
            if (r == selectedRow && c == selectedCol) {
                selectedRow = -1;
                selectedCol = -1;
                updateBoardDisplay();
                return;
            }

            if (clickedPiece != ' ') {
                boolean isWhitePiece = Character.isUpperCase(clickedPiece);
                if (isWhiteTurn == isWhitePiece) {
                    selectedRow = r;
                    selectedCol = c;
                    updateBoardDisplay();
                    return;
                }
            }

            if (isValidMove(selectedRow, selectedCol, r, c)) {

                char pieceToMove = board[selectedRow][selectedCol];
                char capturedPiece = board[r][c];
                boolean isCapture = (capturedPiece != ' ');

                if (isCapture) {
                    final int startR = selectedRow;
                    final int startC = selectedCol;
                    final int destR = r;
                    final int destC = c;

                    selectedRow = -1;
                    selectedCol = -1;
                    isAnimating = true;

                    new Thread(() -> {
                        try {
                            dispatchCaptureAnimation(startR, startC, destR, destC, pieceToMove);
                            SwingUtilities.invokeLater(() -> {
                                finalizeMove(startR, startC, destR, destC, pieceToMove);
                                isAnimating = false;
                            });
                        } catch (Exception ex) {
                            SwingUtilities.invokeLater(() -> {
                                finalizeMove(startR, startC, destR, destC, pieceToMove);
                                isAnimating = false;
                            });
                        }
                    }).start();
                } else {
                    finalizeMove(selectedRow, selectedCol, r, c, pieceToMove);
                }
            } else {
                Toolkit.getDefaultToolkit().beep(); // Illegal move warning sound
                selectedRow = -1;
                selectedCol = -1;
                updateBoardDisplay();
            }
        }
    }

    private boolean isValidMove(int r1, int c1, int r2, int c2) {
        if (!isValidMoveBasic(r1, c1, r2, c2, board))
            return false;
        if (doesMoveResultInCheck(r1, c1, r2, c2))
            return false;
        return true;
    }

    private boolean doesMoveResultInCheck(int r1, int c1, int r2, int c2) {
        char[][] tempBoard = new char[8][8];
        for (int i = 0; i < 8; i++) {
            System.arraycopy(board[i], 0, tempBoard[i], 0, 8);
        }

        tempBoard[r2][c2] = tempBoard[r1][c1];
        tempBoard[r1][c1] = ' ';

        boolean isWhiteTurnCopy = Character.isUpperCase(tempBoard[r2][c2]);
        char myKing = isWhiteTurnCopy ? 'K' : 'k';

        int kingR = -1;
        int kingC = -1;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (tempBoard[r][c] == myKing) {
                    kingR = r;
                    kingC = c;
                    break;
                }
            }
        }

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char p = tempBoard[r][c];
                if (p != ' ' && Character.isUpperCase(p) != isWhiteTurnCopy) {
                    if (isValidMoveBasic(r, c, kingR, kingC, tempBoard))
                        return true;
                }
            }
        }
        return false;
    }

    private boolean isCheckmateOrStalemate() {
        for (int r1 = 0; r1 < 8; r1++) {
            for (int c1 = 0; c1 < 8; c1++) {
                char p = board[r1][c1];
                if (p != ' ' && Character.isUpperCase(p) == isWhiteTurn) {
                    for (int r2 = 0; r2 < 8; r2++) {
                        for (int c2 = 0; c2 < 8; c2++) {
                            if (isValidMove(r1, c1, r2, c2))
                                return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private boolean isKingInCheck(boolean checkingWhiteTurn) {
        char myKing = checkingWhiteTurn ? 'K' : 'k';
        int kingR = -1, kingC = -1;
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                if (board[r][c] == myKing) {
                    kingR = r;
                    kingC = c;
                    break;
                }
            }
        }
        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                char p = board[r][c];
                if (p != ' ' && Character.isUpperCase(p) != checkingWhiteTurn) {
                    if (isValidMoveBasic(r, c, kingR, kingC, board))
                        return true;
                }
            }
        }
        return false;
    }

    private boolean isValidMoveBasic(int r1, int c1, int r2, int c2, char[][] currentBoard) {
        char p = currentBoard[r1][c1];
        char dest = currentBoard[r2][c2];

        if (dest != ' ') {
            if (Character.isUpperCase(p) == Character.isUpperCase(dest))
                return false;
        }

        int dr = r2 - r1;
        int dc = c2 - c1;
        int absR = Math.abs(dr);
        int absC = Math.abs(dc);

        switch (Character.toLowerCase(p)) {
            case 'p':
                int forward = Character.isUpperCase(p) ? -1 : 1;
                int startRow = Character.isUpperCase(p) ? 6 : 1;

                if (dc == 0 && currentBoard[r2][c2] == ' ') {
                    if (dr == forward)
                        return true;
                    if (dr == 2 * forward && r1 == startRow && currentBoard[r1 + forward][c1] == ' ')
                        return true;
                }
                if (absC == 1 && dr == forward && currentBoard[r2][c2] != ' ')
                    return true;
                return false;
            case 'r':
                if (absR == 0 || absC == 0)
                    return isPathClear(r1, c1, r2, c2, currentBoard);
                return false;
            case 'b':
                if (absR == absC)
                    return isPathClear(r1, c1, r2, c2, currentBoard);
                return false;
            case 'q':
                if (absR == 0 || absC == 0 || absR == absC)
                    return isPathClear(r1, c1, r2, c2, currentBoard);
                return false;
            case 'n':
                return (absR == 2 && absC == 1) || (absR == 1 && absC == 2);
            case 'k':
                return absR <= 1 && absC <= 1;
        }
        return false;
    }

    private boolean isPathClear(int r1, int c1, int r2, int c2, char[][] currentBoard) {
        int dirRow = Integer.compare(r2, r1);
        int dirCol = Integer.compare(c2, c1);

        int r = r1 + dirRow;
        int c = c1 + dirCol;

        while (r != r2 || c != c2) {
            if (currentBoard[r][c] != ' ')
                return false;
            r += dirRow;
            c += dirCol;
        }
        return true;
    }

    private void updateBoardDisplay() {
        if (boardPanel == null)
            return;

        for (int r = 0; r < 8; r++) {
            for (int c = 0; c < 8; c++) {
                JButton btn = squares[r][c];

                if ((r + c) % 2 == 0) {
                    btn.setBackground(LIGHT_SQUARE);
                } else {
                    btn.setBackground(DARK_SQUARE);
                }

                if (r == selectedRow && c == selectedCol) {
                    btn.setBackground(HIGHLIGHT);
                } else if (selectedRow != -1 && selectedCol != -1 && isValidMove(selectedRow, selectedCol, r, c)) {
                    btn.setBackground(POSSIBLE_MOVE);
                }

                char p = board[r][c];
                btn.setText(""); // clear text
                if (p != ' ' && pieceIcons.containsKey(p)) {
                    btn.setIcon(pieceIcons.get(p));
                } else {
                    btn.setIcon(null);
                }
            }
        }
    }

    private void showGameOverDialog(boolean inCheck) {
        if (inCheck) {
            String winnerName = isWhiteTurn ? "Black" : "White";
            JOptionPane.showMessageDialog(frame, "🎉 Checkmate! " + winnerName + " wins!", "Checkmate", JOptionPane.INFORMATION_MESSAGE);
        } else {
            JOptionPane.showMessageDialog(frame, "It's a Draw! (Stalemate)", "Game Over", JOptionPane.INFORMATION_MESSAGE);
        }
        resetGame();
    }

    private void dispatchCaptureAnimation(int r1, int c1, int r2, int c2, char piece) throws InterruptedException {
        char p = Character.toLowerCase(piece);
        if (p == 'p') {
            battleCombatAnimation(r1, c1, r2, c2);
        } else if (p == 'r' || p == 'b') {
            performWeaponAnimation(r1, c1, r2, c2, "spear");
        } else if (p == 'n') {
            performWeaponAnimation(r1, c1, r2, c2, "boomerang");
        } else if (p == 'k') {
            performWeaponAnimation(r1, c1, r2, c2, "sword");
        } else if (p == 'q') {
            performWeaponAnimation(r1, c1, r2, c2, "laser");
        } else {
            battleCombatAnimation(r1, c1, r2, c2);
        }
    }

    private void performWeaponAnimation(int r1, int c1, int r2, int c2, String type) throws InterruptedException {
        JButton btn1 = squares[r1][c1];
        JButton btn2 = squares[r2][c2];

        try {
            Point p1 = btn1.getLocationOnScreen();
            Point p2 = btn2.getLocationOnScreen();
            SwingUtilities.convertPointFromScreen(p1, animOverlay);
            SwingUtilities.convertPointFromScreen(p2, animOverlay);

            animOverlay.x1 = p1.x + btn1.getWidth() / 2;
            animOverlay.y1 = p1.y + btn1.getHeight() / 2;
            animOverlay.x2 = p2.x + btn2.getWidth() / 2;
            animOverlay.y2 = p2.y + btn2.getHeight() / 2;
            animOverlay.animType = type;

            ImageIcon ic = weaponIcons.get(type);
            animOverlay.img = (ic != null) ? ic.getImage() : null;
            animOverlay.active = true;

            int steps = 20;
            int delay = 20; // 400ms duration
            for (int i = 0; i <= steps; i++) {
                animOverlay.progress = (double) i / steps;
                animOverlay.repaint();
                Thread.sleep(delay);
            }
        } catch (Exception e) {}

        // Defending button impact flash
        SwingUtilities.invokeLater(() -> btn2.setBackground(Color.RED));
        Thread.sleep(150);
        SwingUtilities.invokeLater(() -> btn2.setIcon(null));
        animOverlay.active = false;
        animOverlay.repaint();
        Thread.sleep(200);
    }

    private void battleCombatAnimation(int r1, int c1, int r2, int c2) throws InterruptedException {
        JButton atkBtn = squares[r1][c1];
        JButton defBtn = squares[r2][c2];

        // "Battle start" aura
        SwingUtilities.invokeLater(() -> {
            atkBtn.setBackground(new Color(100, 150, 255));
            defBtn.setBackground(new Color(255, 100, 100));
        });
        Thread.sleep(500);

        // Trade blows
        for (int i = 0; i < 4; i++) {
            SwingUtilities.invokeLater(() -> atkBtn.setBackground(Color.WHITE));
            Thread.sleep(80);
            SwingUtilities.invokeLater(() -> atkBtn.setBackground(new Color(100, 150, 255)));

            SwingUtilities.invokeLater(() -> defBtn.setBackground(Color.YELLOW));
            Thread.sleep(80);
            SwingUtilities.invokeLater(() -> defBtn.setBackground(new Color(255, 50, 50)));
            Thread.sleep(150);
        }

        SwingUtilities.invokeLater(() -> defBtn.setIcon(null));
        Thread.sleep(300);
    }

    private void finalizeMove(int r1, int c1, int r2, int c2, char pieceToMove) {
        board[r2][c2] = pieceToMove;
        board[r1][c1] = ' ';

        boolean promoted = false;
        if (Character.toLowerCase(pieceToMove) == 'p') {
            if (r2 == 0 || r2 == 7) {
                board[r2][c2] = isWhiteTurn ? 'Q' : 'q';
                promoted = true;
            }
        }

        selectedRow = -1;
        selectedCol = -1;
        isWhiteTurn = !isWhiteTurn;

        updateBoardDisplay();

        if (promoted) {
            triggerGlowAnimation(r2, c2);
        }

        if (isCheckmateOrStalemate()) {
            if (chessTimer != null) chessTimer.stop();
            boolean inCheck = isKingInCheck(isWhiteTurn);
            showGameOverDialog(inCheck);
            return;
        }

        startTimerIfNeeded();

        if (isWhiteTurn) {
            statusLabel.setText("White's Turn!");
            statusLabel.setForeground(Color.BLUE);
        } else {
            statusLabel.setText("Black's Turn!");
            statusLabel.setForeground(new Color(150, 0, 0));
        }
    }

    private void triggerGlowAnimation(int r, int c) {
        new Thread(() -> {
            try {
                JButton btn = squares[r][c];
                Point p = btn.getLocationOnScreen();
                SwingUtilities.convertPointFromScreen(p, animOverlay);

                animOverlay.x1 = p.x + btn.getWidth() / 2;
                animOverlay.y1 = p.y + btn.getHeight() / 2;
                animOverlay.animType = "glow";
                animOverlay.img = null;
                animOverlay.active = true;

                int steps = 20;
                int delay = 30; // 600ms total
                for (int i = 0; i <= steps; i++) {
                    animOverlay.progress = (double) i / steps;
                    animOverlay.repaint();
                    Thread.sleep(delay);
                }

                animOverlay.active = false;
                animOverlay.repaint();
            } catch (Exception e) {}
        }).start();
    }

    private void startTimerIfNeeded() {
        if (chessTimer != null && !chessTimer.isRunning()) {
            chessTimer.start();
        }
    }

    private void updateTimerDisplay() {
        if (whiteTimeBtn != null) {
            int wMin = whiteTimeLeft / 60;
            int wSec = whiteTimeLeft % 60;
            whiteTimeBtn.setText(String.format("White: %d:%02d", wMin, wSec));
        }
        if (blackTimeBtn != null) {
            int bMin = blackTimeLeft / 60;
            int bSec = blackTimeLeft % 60;
            blackTimeBtn.setText(String.format("Black: %d:%02d", bMin, bSec));
        }
    }

    private void handleTimeOut(String player) {
        if (chessTimer != null)
            chessTimer.stop();
        String winner = player.equals("White") ? "Black" : "White";
        JOptionPane.showMessageDialog(frame, "⏱️ Time's up for " + player + "! " + winner + " wins!", "Time Out",
                JOptionPane.INFORMATION_MESSAGE);
        resetGame();
    }

    private void resetGame() {
        char[][] newBoard = {
                { 'r', 'n', 'b', 'q', 'k', 'b', 'n', 'r' },
                { 'p', 'p', 'p', 'p', 'p', 'p', 'p', 'p' },
                { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
                { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
                { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
                { ' ', ' ', ' ', ' ', ' ', ' ', ' ', ' ' },
                { 'P', 'P', 'P', 'P', 'P', 'P', 'P', 'P' },
                { 'R', 'N', 'B', 'Q', 'K', 'B', 'N', 'R' }
        };
        for (int i = 0; i < 8; i++)
            System.arraycopy(newBoard[i], 0, board[i], 0, 8);
        isWhiteTurn = true;
        selectedRow = -1;
        selectedCol = -1;

        if (chessTimer != null)
            chessTimer.stop();
        whiteTimeLeft = 300;
        blackTimeLeft = 300;
        updateTimerDisplay();

        statusLabel.setText("White's Turn!");
        statusLabel.setForeground(Color.BLUE);
        updateBoardDisplay();
    }
}
