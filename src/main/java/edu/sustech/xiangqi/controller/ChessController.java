package edu.sustech.xiangqi.controller;

import edu.sustech.xiangqi.model.Board;
import edu.sustech.xiangqi.model.Piece;
import edu.sustech.xiangqi.view.BoardPanel;
import edu.sustech.xiangqi.view.ChessFrame;
import edu.sustech.xiangqi.model.AIPlayer;
import edu.sustech.xiangqi.model.MoveRecord;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

// 处理点击和选中状态
public class ChessController extends MouseAdapter {
    private final Board board;
    private final BoardPanel boardPanel;
    private final ChessFrame frame;     

    // 默认 -1 没有选中任何棋子
    private int selectedRow = -1;
    private int selectedCol = -1;
    private boolean isGameOver = false;

    private int redUndoCount = 0;    
    private int blackUndoCount = 0;  

    private boolean isAIThinking = false;
    private boolean isAIMode = false; 
    private boolean isAIRed = false;  

    // 每局递增，用于丢弃上一局遗留的 AI 结果
    private int gameId = 0;

    public ChessController(Board board, BoardPanel boardPanel, ChessFrame frame) {
        this.board = board;
        this.boardPanel = boardPanel;
        this.frame = frame;
    }

    @Override
    public void mouseClicked(MouseEvent event) {
        if (isGameOver || isAIThinking) return;
        if (!SwingUtilities.isLeftMouseButton(event)) {
            return;
        }

        Point position = boardPanel.getIntersectionAt(event.getX(), event.getY());
        if (position != null) {
            handleClick(position.y, position.x);
        }
    }

    private void handleClick(int row, int col) {
        if (isGameOver || isAIThinking) return;
        if (row == selectedRow && col == selectedCol) {
            clearSelection();
            return;
        }

        Piece clickedPiece = board.getPieceAt(row, col);
        boolean isRedTurn = board.isRedTurn();

        if (isAIMode && isRedTurn == isAIRed) {
            return;
        }

        if (selectedRow == -1) {
            if (clickedPiece != null) {
                //判断是不是选了对方的棋子
                if (clickedPiece.isRed() != isRedTurn) {
                    return;
                }
                select(row, col);
            }
            return;
        }

        //切换选中
        Piece selectedPiece = board.getPieceAt(selectedRow, selectedCol);
        if (clickedPiece != null && clickedPiece.isRed() == selectedPiece.isRed()) {
            select(row, col);
            return;
        }

        boolean moveSuccess = board.tryMove(selectedRow, selectedCol, row, col);
        if (moveSuccess) {
            boardPanel.showLastMove(selectedRow, selectedCol, row, col);
            clearSelection();
            refreshStatus("");
            
            checkGameOver();

            if (isAIMode && board.isRedTurn() == isAIRed && !isGameOver) {
                triggerAIMove();
            }
        } else {
            boolean isCurrentSideInCheck = board.isInCheck(isRedTurn);
            if (isCurrentSideInCheck) {
                JOptionPane.showMessageDialog(boardPanel, 
                    "你正在被将军，请应将", 
                    "将军警报", JOptionPane.WARNING_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(boardPanel, 
                    "操作不合法", 
                    "违规操作", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    private void select(int row, int col) {
        selectedRow = row;
        selectedCol = col;
        boardPanel.showSelection(row, col);
    }

    private void clearSelection() {
        selectedRow = -1;
        selectedCol = -1;
        boardPanel.showSelection(-1, -1);
    }

    /*刷新状态栏。prefix 可以为空，例如 "已撤回红方的棋。"。
      统一处理：当前回合、是否被将军、剩余悔棋次数、游戏结束。*/
    private void refreshStatus(String prefix) {
        String p = (prefix == null) ? "" : prefix;

        if (isGameOver) {
            frame.updateStatus(p.isEmpty() ? "游戏结束" : p, true);
            return;
        }

        boolean redTurn = board.isRedTurn();
        String sideName = redTurn ? "红方" : "黑方";
        boolean inCheck = board.isInCheck(redTurn);

        String text = p + "当前回合：" + sideName
                + (inCheck ? "正被将军！" : "")
                + " (剩余悔棋次数 红:" + redUndoCount + " 黑:" + blackUndoCount + ")";
        frame.updateStatus(text, inCheck);
    }

    private void checkGameOver() {
        boolean sideToMove = board.isRedTurn();

        if (!board.getAllLegalMoves(sideToMove).isEmpty()) {
            return;
        }

        String winner = sideToMove ? "黑方" : "红方";

        JOptionPane.showMessageDialog(
                boardPanel,
                winner + "胜！",
                "游戏结束",
                JOptionPane.INFORMATION_MESSAGE);
        isGameOver = true;
        refreshStatus(winner + "胜！游戏结束");
    }

    //新游戏
    public void resetGame() {
        // 1. 先把选项收集到局部变量，任何一步取消都不改变当前对局
        int modeChoice = JOptionPane.showConfirmDialog(frame,
                "是否开启人机对战模式？",
                "游戏模式选择",
                JOptionPane.YES_NO_OPTION);
        if (modeChoice == JOptionPane.CLOSED_OPTION) {
            return;
        }

        boolean newAIMode = (modeChoice == JOptionPane.YES_OPTION);
        boolean newAIRed = false;
        if (newAIMode) {
            int colorChoice = JOptionPane.showConfirmDialog(frame,
                    "你想执红（先手）还是执黑（后手）？\n选“是”执红，选“否”执黑。",
                    "选择阵营",
                    JOptionPane.YES_NO_OPTION);
            if (colorChoice == JOptionPane.CLOSED_OPTION) {
                return;
            }
            newAIRed = (colorChoice == JOptionPane.NO_OPTION);
        }

        int newMaxUndo = 0;
        while (true) {
            String input = JOptionPane.showInputDialog(frame,
                    "请输入双方各自允许的最大悔棋次数（必须是非负整数）：",
                    "游戏设置",
                    JOptionPane.QUESTION_MESSAGE);
            if (input == null) {
                return;
            }

            try {
                newMaxUndo = Integer.parseInt(input.trim());
                if (newMaxUndo < 0) {
                    JOptionPane.showMessageDialog(frame,
                            "输入不合法！悔棋次数必须是非负整数。",
                            "输入错误",
                            JOptionPane.ERROR_MESSAGE);
                    continue;
                }
                break;
            } catch (NumberFormatException e) {
                JOptionPane.showMessageDialog(frame,
                        "输入不合法！悔棋次数必须是非负整数。",
                        "输入错误",
                        JOptionPane.ERROR_MESSAGE);
            }
        }

        // 2. 所有输入都确认后，才真正开始新局
        isAIMode = newAIMode;
        isAIRed = newAIRed;

        redUndoCount = newMaxUndo;
        blackUndoCount = newMaxUndo;

        gameId++;              // 让旧 AI 线程的结果失效
        isAIThinking = false;

        board.initializePieces();
        boardPanel.clearLastMove();
        clearSelection();
        isGameOver = false;
        refreshStatus("");

        if (isAIMode && isAIRed) {
            triggerAIMove();
        }
    }

    //认输
    public void resign() {
        if (isGameOver) {
            return;
        }

        // 人机模式：认输的永远是玩家；双人模式：当前轮到的一方认输
        boolean loserIsRed = isAIMode ? !isAIRed : board.isRedTurn();
        String loserName = loserIsRed ? "红方" : "黑方";
        String winner = loserIsRed ? "黑方" : "红方";

        int choice = JOptionPane.showConfirmDialog(frame,
                "确定要认输吗？认输方：" + loserName,
                "认输",
                JOptionPane.YES_NO_OPTION);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }

        JOptionPane.showMessageDialog(frame,
                winner + "胜！（对方认输）",
                "游戏结束",
                JOptionPane.INFORMATION_MESSAGE);

        isGameOver = true;
        refreshStatus(winner + "胜！（对方认输）");
    }

    //求和
    public void agreeDraw() {
        if (isGameOver) {
            return;
        }

        if (isAIMode) {
            JOptionPane.showMessageDialog(frame,
                    "游戏结束，双方和棋！",
                    "和棋",
                    JOptionPane.INFORMATION_MESSAGE);
            isGameOver = true;
            refreshStatus("双方和棋！");
            return;
        }

        int choice = JOptionPane.showConfirmDialog(frame,
                "对方同意和棋吗？",
                "求和",
                JOptionPane.YES_NO_OPTION);

        if (choice == JOptionPane.YES_OPTION) {
            JOptionPane.showMessageDialog(frame,
                    "游戏结束，双方和棋！",
                    "和棋",
                    JOptionPane.INFORMATION_MESSAGE);
            isGameOver = true;
            refreshStatus("双方和棋！");
        }
    }

    //悔棋
    public void undo() {
        if (isGameOver || isAIThinking) return;

        boolean isLastMoverRed = !board.isRedTurn(); 
        boolean playerIsRed = !isAIRed;
        if (isAIMode) {
            if(board.getHistory().size()<=1){
                JOptionPane.showMessageDialog(null, "已经没有棋可以悔了！");
                return;
            }
            if (playerIsRed && redUndoCount <= 0) {
                JOptionPane.showMessageDialog(null, "你的悔棋次数已用完！");
                return;
            } else if (!playerIsRed && blackUndoCount <= 0) {
                JOptionPane.showMessageDialog(null, "你的悔棋次数已用完！");
                return;
            }
            if (playerIsRed) redUndoCount--;
            else blackUndoCount--;
            board.undoMove();
            board.undoMove();
        } else {
            if (board.getHistory().isEmpty()) {
                JOptionPane.showMessageDialog(null, "已经没有棋可以悔了！");
                return;
            }
            if (isLastMoverRed && redUndoCount <= 0) {
                JOptionPane.showMessageDialog(null, "红方悔棋次数已用完，无法撤回红方的棋！");
                return;
            } else if (!isLastMoverRed && blackUndoCount <= 0) {
                JOptionPane.showMessageDialog(null, "黑方悔棋次数已用完，无法撤回黑方的棋！");
                return;
            }
            if (isLastMoverRed) redUndoCount--;
            else blackUndoCount--;
            board.undoMove();
        }
        clearSelection();
        boardPanel.clearLastMove();
        
        if (isAIMode) {
            refreshStatus("已撤回你的棋。");
        } else {
            String lastMoverName = isLastMoverRed ? "红方" : "黑方";
            refreshStatus("已撤回" + lastMoverName + "的棋。");
        }
    }

    private void triggerAIMove() {
        isAIThinking = true;
        frame.updateStatus("AI 正在思考中，请稍候...", false);

        final int requestGameId = gameId;
        // 在 EDT 上拍快照：AI 线程只读这份快照，
        // 即使玩家马上开新局，也不会读到重置到一半的棋盘。
        final Board snapshot = board.copy();
        final AIPlayer ai = new AIPlayer(snapshot, isAIRed);

        new Thread(() -> {
            MoveRecord aiMove = null;
            Exception failure = null;
            try {
                aiMove = ai.findBestMove(4);
            } catch (Exception ex) {
                failure = ex;
            }

            final MoveRecord result = aiMove;
            final Exception error = failure;
            SwingUtilities.invokeLater(() -> {
                // 这一局已经被“新游戏”取代：丢弃结果。
                // 不要动 isAIThinking：新一局可能已经又开了一个 AI 线程。
                if (requestGameId != gameId) {
                    return;
                }

                isAIThinking = false;

                if (error != null) {
                    error.printStackTrace();
                    JOptionPane.showMessageDialog(frame,
                            "AI 计算出现异常，本回合已停止。\n请点击“新游戏”重试。\n" + error,
                            "AI 错误",
                            JOptionPane.ERROR_MESSAGE);
                    frame.updateStatus("AI 计算异常，请点击“新游戏”重试。", true);
                    return;
                }

                if (isGameOver) {
                    return;
                }

                if (result == null) {
                    // AI 没有任何合法走法，按困毙/将死处理
                    refreshStatus("");
                    checkGameOver();
                    return;
                }

                if (!board.tryMove(result.fromRow, result.fromCol, result.toRow, result.toCol)) {
                    // 理论上不会发生；避免显示一步并没有落子的“上一步”
                    frame.updateStatus("AI 走法失效，请点击“新游戏”重试。", true);
                    return;
                }

                boardPanel.showLastMove(result.fromRow, result.fromCol, result.toRow, result.toCol);
                refreshStatus("");
                checkGameOver();
            });
        }, "xiangqi-ai").start();
    }
}
