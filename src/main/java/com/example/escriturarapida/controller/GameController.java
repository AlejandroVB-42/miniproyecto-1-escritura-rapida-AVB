package com.example.escriturarapida.controller;
import com.example.escriturarapida.interfaces.IGameEventListener;
import com.example.escriturarapida.interfaces.KeyboardInputAdapter;
import com.example.escriturarapida.interfaces.MouseSubmitAdapter;
import com.example.escriturarapida.interfaces.ITypingEventHandler;
import com.example.escriturarapida.model.words.ScoreRecord;
import com.example.escriturarapida.model.game.GameAdapter;
import com.example.escriturarapida.model.game.IGame;
import com.example.escriturarapida.model.words.WordAdapter;
import com.example.escriturarapida.view.GameOverStage;
import com.example.escriturarapida.view.MenuStage;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.util.Duration;

/**
 * JavaFX controller for the main game screen ({@code game-view.fxml}).
 * <p>
 * Manages the full lifecycle of a game session: initialising state, driving
 * the per-second countdown timer via an inner {@link GameTimerTask}, processing
 * player input through the {@link ITypingEventHandler} contract, and reacting
 * to game events through the {@link IGameEventListener} contract.
 * </p>
 *
 * <p>Design decisions:</p>
 * <ul>
 *   <li><strong>Adapter pattern</strong> – delegates word selection to
 *       {@link WordAdapter} and game-state management to {@link GameAdapter},
 *       keeping the controller free of business logic.</li>
 *   <li><strong>Inner class timer</strong> – {@link GameTimerTask} is a private
 *       inner class so it can access the enclosing controller's fields directly
 *       without exposing them.</li>
 *   <li><strong>Platform.runLater</strong> – focus requests are deferred to the
 *       JavaFX thread to guarantee the field is focusable after each level
 *       transition.</li>
 * </ul>
 *
 * @author EscrituraRápida Team
 * @version 1.0
 * @see ITypingEventHandler
 * @see IGameEventListener
 * @see GameAdapter
 */
public class GameController implements ITypingEventHandler, IGameEventListener {

    /** Creates a new {@code GameController} instance (called by the FXMLLoader). */
    public GameController() {}

    /** Displays the current level number (e.g. {@code 01}, {@code 02}). */
    @FXML private Text labelLevel;

    /** Displays the remaining seconds for the current level. */
    @FXML private Text labelTime;

    /** Visual progress bar that shrinks as time runs out. */
    @FXML private ProgressBar progressTime;

    /** Displays the word or phrase the player must type. */
    @FXML private Text labelWord;

    /** Text field where the player types the answer. */
    @FXML private TextField fieldAnswer;

    /** Icon shown alongside the feedback message (✅ or ❌). */
    @FXML private Text iconFeedback;

    /** Text label that shows the result message after each submission. */
    @FXML private Text labelFeedback;

    /** Button that submits the current answer; disabled while the field is empty. */
    @FXML private Button buttonValidate;

    /** Footer label showing the number of levels successfully completed. */
    @FXML private Text labelSuccesses;

    /** Footer label showing the average time used per completed level. */
    @FXML private Text labelAverage;

    /** Footer button that stops the game and returns to the main menu. */
    @FXML private Button buttonRestart;

    /** Holds the current game session state (level, time, word, game-over flag). */
    private IGame gameState;

    /** JavaFX {@link Timeline} that fires one tick per second for the countdown. */
    private Timeline timeline;

    /** Accumulates the total seconds used across all completed levels for the average calculation. */
    private int totalTimeUsed;

    /** Seconds remaining at which the timer colour switches to the warning colour. */
    private static final int TIMER_WARNINGTHRESHOLD = 5;

    /** Normal timer colour (golden). */
    private static final String COLOR_TIMER_NORMAL  = "#C9A84C";

    /** Warning timer colour (red-orange), shown when time is almost up. */
    private static final String COLOR_TIMER_WARNING = "#FF7043";

    /** Colour applied to feedback text on a correct answer (green). */
    private static final String COLOR_SUCCESS = "#70C870";

    /** Colour applied to feedback text on a wrong answer or timeout (red). */
    private static final String COLOR_ERROR   = "#FC5C65";

    /**
     * Called automatically by the {@link javafx.fxml.FXMLLoader} after all
     * {@code @FXML} fields have been injected.
     * <p>
     * Initialises the game state, wires up the input adapters, and starts
     * the first level.
     * </p>
     */
    @FXML
    private void initialize() {
        gameState = new GameAdapter(new WordAdapter());
        totalTimeUsed = 0;

        buttonValidate.disableProperty().bind(fieldAnswer.textProperty().isEmpty());

        KeyboardInputAdapter keyboardAdapter = new KeyboardInputAdapter(this, fieldAnswer);
        MouseSubmitAdapter mouseAdapter = new MouseSubmitAdapter(this, fieldAnswer);
        fieldAnswer.setOnKeyPressed(keyboardAdapter);
        buttonValidate.setOnAction(mouseAdapter);

        buttonRestart.setOnAction(e -> navigateToMenu());

        startLevel();
    }

    /**
     * Prepares and starts a new level.
     * <p>
     * Updates the level label and word label from the current game state,
     * resets the answer field, clears any previous feedback, refreshes the
     * timer display, and starts the countdown.  Focus is deferred via
     * {@link Platform#runLater} so the field is ready to receive keystrokes
     * immediately after the scene transition.
     * </p>
     */
    private void startLevel() {
        labelLevel.setText(String.format("%02d", gameState.getCurrentLevel()));
        labelWord.setText(gameState.getCurrentWord());

        fieldAnswer.clear();
        fieldAnswer.setDisable(false);
        clearFeedback();
        Platform.runLater(() -> fieldAnswer.requestFocus());

        updateTimerDisplay();
        startTimer();
    }

    /**
     * Starts (or restarts) the per-second countdown {@link Timeline}.
     * <p>
     * Any previously running timeline is stopped before a new one is created,
     * preventing duplicate ticks.
     * </p>
     */
    private void startTimer() {
        if (timeline != null) {
            timeline.stop();
        }

        timeline = new Timeline(new KeyFrame(Duration.seconds(1), new GameTimerTask()));
        timeline.setCycleCount(Timeline.INDEFINITE);
        timeline.play();
    }

    /**
     * Stops the countdown {@link Timeline} if it is currently running.
     * <p>
     * Safe to call even when the timeline is {@code null} or already stopped.
     * </p>
     */
    public void stopTimer() {
        if (timeline != null) {
            timeline.stop();
        }
    }

    /**
     * Refreshes the time label, progress bar and timer colour to reflect the
     * current value of {@link IGame#getTimeRemaining()}.
     * <p>
     * The progress bar value is normalised to {@code [0.0, 1.0]} relative to
     * the maximum time for the current level.  When fewer than
     * {@value #TIMER_WARNINGTHRESHOLD} seconds remain the label switches to
     * {@link #COLOR_TIMER_WARNING}.
     * </p>
     */
    private void updateTimerDisplay() {
        int time = gameState.getTimeRemaining();
        int maxTime = gameState.calculateTimeForLevel(gameState.getCurrentLevel());
        double progress = (maxTime > 0) ? (double) time / maxTime : 0.0;

        labelTime.setText(String.valueOf(time));
        progressTime.setProgress(progress);

        String color = (time <= TIMER_WARNINGTHRESHOLD) ? COLOR_TIMER_WARNING : COLOR_TIMER_NORMAL;
        labelTime.setStyle(labelTime.getStyle()
                .replaceAll("-fx-fill: #[0-9A-Fa-f]{6};?", "")
                + "-fx-fill: " + color + ";");
    }

    /**
     * Updates the footer stats (aciertos and tiempo promedio).
     */
    private void updateFooterStats() {
        int completed = gameState.getLastCompletedLevel();
        labelSuccesses.setText(String.valueOf(completed));
        if (completed > 0) {
            double avg = (double) totalTimeUsed / completed;
            labelAverage.setText(String.format("%.1f s", avg));
        }
    }

    // ── TypingEventHandler ────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     * Compares player input with the current word (exact, case-sensitive).
     * <p>
     * If correct → level up.<br>
     * If incorrect → clears the field and shows error feedback while the timer
     * keeps running so the player can retry. Game Over only happens when time
     * runs out (see {@link #onTimerExpired}).
     * </p>
     *
     * @param input the text currently entered by the player
     */
    @Override
    public void onSubmitAnswer(String input) {
        if (gameState.isGameOver()) return;

        if (gameState.getCurrentWord().equals(input)) {
            stopTimer();
            fieldAnswer.setDisable(true);
            int timeUsed = gameState.calculateTimeForLevel(gameState.getCurrentLevel())
                    - gameState.getTimeRemaining();
            totalTimeUsed += timeUsed;

            gameState.nextLevel();
            onLevelUp(gameState.getCurrentLevel());
        } else {
            // Wrong answer: clear the field and let the timer keep running
            fieldAnswer.clear();
            fieldAnswer.requestFocus();
            showFeedback(false, "❌  Incorrecto, ¡sigue intentando!");

            // Auto-hide the error hint after 1 second
            Timeline resetFeedback = new Timeline(
                    new KeyFrame(Duration.seconds(1), e -> clearFeedback()));
            resetFeedback.play();
        }
    }

    /**
     * {@inheritDoc}
     * Validates whatever the player typed when the timer hits zero.
     */
    @Override
    public void onTimerExpired() {
        Platform.runLater(() -> {
            if (gameState.isGameOver()) return;
            fieldAnswer.setDisable(true);
            String input = fieldAnswer.getText();

            if (gameState.getCurrentWord().equals(input)) {
                int timeUsed = gameState.calculateTimeForLevel(gameState.getCurrentLevel());
                totalTimeUsed += timeUsed;
                gameState.nextLevel();
                onLevelUp(gameState.getCurrentLevel());
            } else {
                showFeedback(false, "⏰  ¡Tiempo agotado!  La palabra era: \"" + gameState.getCurrentWord() + "\"");
                ScoreRecord score = new ScoreRecord(gameState.getLastCompletedLevel(), 0);
                gameState.setGameOver();                Timeline delay = new Timeline(new KeyFrame(Duration.seconds(1.5),
                        e -> navigateToGameOver(score)));
                delay.play();
            }
        });
    }

    // ── GameEventListener ─────────────────────────────────────────────────────

    /**
     * {@inheritDoc}
     * Shows a success message and schedules the next level after a short pause.
     *
     * @param level the new level number
     */
    @Override
    public void onLevelUp(int level) {
        showFeedback(true, "¡Correcto! ✦ ¡Nivel superado!");
        updateFooterStats();
        Timeline delay = new Timeline(new KeyFrame(Duration.seconds(0.8), e -> startLevel()));
        delay.play();
    }

    /**
     * {@inheritDoc}
     * Shows an error message briefly, then navigates to the game-over screen.
     *
     * @param score the final {@link ScoreRecord}
     */
    @Override
    public void onGameOver(ScoreRecord score) {
        showFeedback(false, "Incorrecto. La palabra era: \"" + gameState.getCurrentWord() + "\"");
        updateFooterStats();
        Timeline delay = new Timeline(new KeyFrame(Duration.seconds(1.5),
                e -> navigateToGameOver(score)));
        delay.play();
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    /**
     * Displays feedback text and icon with the appropriate colour.
     *
     * @param success {@code true} for correct answer (green), {@code false} for error (red)
     * @param message the message to display
     */
    private void showFeedback(boolean success, String message) {
        String colour = success ? COLOR_SUCCESS : COLOR_ERROR;
        String icon   = success ? "✅" : "❌";

        labelFeedback.setText(message);
        labelFeedback.setStyle(labelFeedback.getStyle()
                .replaceAll("-fx-fill:\\s*#[0-9A-Fa-f]{6};?", "")
                + " -fx-fill: " + colour + ";");

        iconFeedback.setText(icon);
        iconFeedback.setVisible(true);
    }

    /**
     * Clears the feedback area (icon hidden, text empty).
     */
    private void clearFeedback() {
        labelFeedback.setText("");
        iconFeedback.setVisible(false);
    }

    /**
     * Navigates to the game-over screen with the final score.
     *
     * @param score the player's final {@link ScoreRecord}
     */
    private void navigateToGameOver(ScoreRecord score) {
        Stage stage = (Stage) labelLevel.getScene().getWindow();
        try {
            GameOverStage.show(stage, score);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Navigates back to the main menu (triggered by the Reiniciar footer button).
     */
    private void navigateToMenu() {
        stopTimer();
        Stage stage = (Stage) buttonRestart.getScene().getWindow();
        try {
            MenuStage.show(stage);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // =========================================================================
    // Inner class: GameTimerTask
    // =========================================================================

    /**
     * Inner class acting as the per-second tick handler for the game timer.
     * <p>
     * Registered as the {@link KeyFrame} action on the game {@link Timeline}.
     * Decrements {@link IGame#getTimeRemaining()} each tick and delegates
     * to {@link ITypingEventHandler#onTimerExpired()} when it reaches zero.
     * </p>
     *
     * <p>Using an inner class gives it direct access to the enclosing controller's
     * state while keeping the timer logic fully encapsulated.</p>
     */
    private class GameTimerTask implements javafx.event.EventHandler<ActionEvent> {

        /**
         * Called once per second by the enclosing {@link Timeline}.
         *
         * @param event the {@link ActionEvent} fired by the key frame
         */
        @Override
        public void handle(ActionEvent event) {
            int remaining = gameState.getTimeRemaining() - 1;
            gameState.setTimeRemaining(remaining);
            updateTimerDisplay();

            if (remaining <= 0) {
                timeline.stop();
                onTimerExpired();
            }
        }
    }
}