package com.dbu.maintenance.presentation;

import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.effect.DropShadow;
import javafx.scene.paint.Color;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import javafx.stage.Screen;
import java.util.*;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.dbu.maintenance.application.validation.AccountRules;
import com.dbu.maintenance.application.validation.TechnicianSkills;

public class MainApp extends Application {
    private static final String API_BASE = System.getenv().getOrDefault("MAINTENANCE_SERVER_URL", "http://localhost:8080");
    private final ApiClient apiClient = new ApiClient();
    private String user, pass;
    private Button signInButton;
    private PasswordField signInPassword;
    private TextField visibleSignInPassword;
    private ToggleButton showSignInPassword;
    private java.util.List<javafx.scene.Node> authChildren;
    private final ObjectMapper mapper = new ObjectMapper();
    private Label dashboardMessage;
    private String currentRole;
    private Runnable signOutAction;
    private Button adminUndoButton;
    private Button adminRedoButton;

    @Override
    public void start(Stage stage) {
        stage.setTitle("Campus Maintenance | DBU");
        Label message = new Label(" ");
        message.setWrapText(true);
        TextField loginName = new TextField();
        loginName.setPromptText("DBU ID or username");
        PasswordField loginPassword = new PasswordField();
        signInPassword = loginPassword;
        loginPassword.setPromptText("Password");
        TextField visiblePassword = new TextField();
        visibleSignInPassword = visiblePassword;
        visiblePassword.setPromptText("Password");
        visiblePassword.setVisible(false);
        visiblePassword.setManaged(false);
        StackPane passwordInput = new StackPane(loginPassword, visiblePassword);
        HBox.setHgrow(passwordInput, Priority.ALWAYS);
        ToggleButton showPassword = new ToggleButton("Show");
        showSignInPassword = showPassword;
        showPassword.setAccessibleText("Show password");
        showPassword.setOnAction(e -> {
            boolean reveal = showPassword.isSelected();
            if (reveal) {
                visiblePassword.setText(loginPassword.getText());
                loginPassword.clear();
            } else {
                loginPassword.setText(visiblePassword.getText());
                visiblePassword.clear();
            }
            loginPassword.setVisible(!reveal);
            loginPassword.setManaged(!reveal);
            visiblePassword.setVisible(reveal);
            visiblePassword.setManaged(reveal);
            showPassword.setText(reveal ? "Hide" : "Show");
            showPassword.setAccessibleText(reveal ? "Hide password" : "Show password");
            (reveal ? visiblePassword : loginPassword).requestFocus();
        });
        HBox passwordRow = new HBox(6, passwordInput, showPassword);
        Button login = new Button("Sign in");
        signInButton = login;
        login.setMaxWidth(Double.MAX_VALUE);
        login.setDefaultButton(true);
        Button forgotPassword = new Button("Forgot password?");
        forgotPassword.setStyle("-fx-background-color: transparent;-fx-text-fill: #2563eb;-fx-underline: true;");
        VBox loginForm = authForm("Welcome back", "Sign in with your campus account to follow maintenance requests.",
                new Label("DBU ID or username"), loginName, new Label("Password"), passwordRow, login, forgotPassword);
        TextField fullName = new TextField();
        fullName.setPromptText("Your full name");
        TextField universityId = new TextField();
        universityId.setPromptText("DBU1234567");
        PasswordField password = new PasswordField();
        password.setPromptText("At least 8 characters");
        PasswordField confirmPassword = new PasswordField();
        confirmPassword.setPromptText("Re-enter your password");
        ComboBox<String> role = new ComboBox<>();
        role.getItems().addAll("STUDENT", "STAFF");
        role.setValue("STUDENT");
        role.setMaxWidth(Double.MAX_VALUE);
        Label registerFeedback = new Label(" ");
        registerFeedback.setWrapText(true);
        registerFeedback.setMaxWidth(Double.MAX_VALUE);
        registerFeedback.setStyle("-fx-text-fill: #b91c1c;");
        Button register = new Button("Create account");
        register.setMaxWidth(Double.MAX_VALUE);
        VBox registerForm = authForm("Create your account",
                "Register as a student or staff member (including lecturers). Your DBU ID is your username.",
                new Label("Full name"), fullName, new Label("DBU ID (your username)"), universityId,
                new Label("Account type"), role, new Label("Password"), password, new Label("Confirm password"),
                confirmPassword, registerFeedback, register);
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(new Tab("Sign in", loginForm), new Tab("Register", registerForm));
        tabs.getSelectionModel().selectedIndexProperty().addListener((obs, oldIndex, newIndex) -> {
            boolean signingIn = newIndex.intValue() == 0;
            login.setDefaultButton(signingIn);
            register.setDefaultButton(!signingIn);
            if (!signingIn) {
                showRegistrationMessage(message, registerFeedback, "Complete the form, then click Create account.", true);
            }
        });
        VBox shell = new VBox(10);
        shell.setPadding(new Insets(16));
        shell.setAlignment(Pos.TOP_CENTER);
        shell.setStyle("-fx-background-color: #f3f6fb;");
        Label brand = new Label("DBU  /  CAMPUS CARE");
        brand.setStyle("-fx-font-size: 13px;-fx-font-weight: bold;-fx-text-fill: #2563eb;");
        Label title = new Label("Campus Maintenance");
        title.setStyle("-fx-font-size: 25px;-fx-font-weight: bold;-fx-text-fill: #14213d;");
        Label subtitle = new Label("Request help. Track every repair.");
        subtitle.setStyle("-fx-text-fill: #64748b;");
        shell.getChildren().addAll(brand, title, subtitle, message, tabs);
        authChildren = java.util.List.copyOf(shell.getChildren());
        forgotPassword.setOnAction(e -> resetPassword(message));
        login.setOnAction(e -> {
            String name = loginName.getText().trim();
            String enteredPassword = showPassword.isSelected() ? visiblePassword.getText() : loginPassword.getText();
            if (name.isEmpty() || enteredPassword.isEmpty()) {
                showMessage(message, "Enter your DBU ID or username and password.", false);
                return;
            }
            login.setDisable(true);
            showMessage(message, "Signing in…", true);
            user = name;
            pass = enteredPassword;
            call(API_BASE, "GET", "/api/auth/me", null, true)
                    .thenAccept(profile -> javafx.application.Platform.runLater(() -> {
                        if (isSuccess(profile)) {
                            clearSignInPassword();
                            user = String.valueOf(jsonObject(profile).getOrDefault("username", user));
                            showRoleDashboard(shell, API_BASE, profile);
                        } else {
                            user = null;
                            pass = null;
                            clearSignInPassword();
                            login.setDisable(false);
                            showMessage(message, errorText(profile), false);
                        }
                    }));
        });
        register.setOnAction(e -> {
            String n = fullName.getText().trim(), pw = password.getText(), dbuId = universityId.getText().trim();
            if (n.isEmpty()) {
                showRegistrationMessage(message, registerFeedback, "Enter your full name.", false);
                return;
            }
            if (dbuId.isEmpty()) {
                showRegistrationMessage(message, registerFeedback, "Enter your DBU ID.", false);
                return;
            }
            if (!AccountRules.validUniversityId(dbuId)) {
                showRegistrationMessage(message, registerFeedback,
                        "DBU ID must start with DBU and be followed by exactly 7 digits.", false);
                return;
            }
            if (pw.isEmpty() || confirmPassword.getText().isEmpty()) {
                showRegistrationMessage(message, registerFeedback, "Enter and confirm your password.", false);
                return;
            }
            if (!AccountRules.validPassword(pw)) {
                showRegistrationMessage(message, registerFeedback,
                        "Password must contain at least 8 characters.", false);
                return;
            }
            if (!pw.equals(confirmPassword.getText())) {
                showRegistrationMessage(message, registerFeedback, "Passwords do not match.", false);
                return;
            }
            register.setDisable(true);
            showRegistrationMessage(message, registerFeedback, "Creating your account...", true);
            try {
                String body = jsonString(Map.of("password", pw, "fullName", n, "role", role.getValue(),
                        "universityId", dbuId));
                call(API_BASE, "POST", "/api/auth/register", body, false)
                        .whenComplete((response, failure) -> javafx.application.Platform.runLater(() -> {
                            register.setDisable(false);
                            if (failure != null || response == null) {
                                showRegistrationResult(message, registerFeedback,
                                        "Registration could not reach the server. Check that the server is running and try again.",
                                        false);
                                return;
                            }
                            if (!isSuccess(response)) {
                                showRegistrationResult(message, registerFeedback, errorText(response), false);
                                return;
                            }
                            showRegistrationMessage(message, registerFeedback,
                                    "Account created. Sign in with your DBU ID and password.", true);
                            showAlert("Account created",
                                    "Your account was created. Sign in with your DBU ID and password.");
                            password.clear();
                            confirmPassword.clear();
                            loginName.setText(dbuId.toUpperCase(Locale.ROOT));
                            tabs.getSelectionModel().select(0);
                        }));
            } catch (RuntimeException exception) {
                register.setDisable(false);
                showRegistrationResult(message, registerFeedback,
                        "Could not submit registration: " + exception.getMessage(), false);
            }
        });
        ScrollPane page = new ScrollPane(shell);
        page.setFitToWidth(true);
        page.setStyle("-fx-background: #f3f6fb; -fx-background-color: #f3f6fb;");
        stage.setMinWidth(380);
        stage.setMinHeight(420);
        double authHeight = Math.max(420, Math.min(640, Screen.getPrimary().getVisualBounds().getHeight() - 40));
        stage.setScene(new Scene(page, 420, authHeight));
        stage.show();
    }

    private void clearSignInPassword() {
        signInPassword.clear();
        visibleSignInPassword.clear();
        showSignInPassword.setSelected(false);
        showSignInPassword.setText("Show");
        showSignInPassword.setAccessibleText("Show password");
        signInPassword.setVisible(true);
        signInPassword.setManaged(true);
        visibleSignInPassword.setVisible(false);
        visibleSignInPassword.setManaged(false);
    }

    private VBox authForm(String heading, String detail, javafx.scene.Node... fields) {
        Label h = new Label(heading);
        h.setStyle("-fx-font-size: 18px;-fx-font-weight: bold;-fx-text-fill: #14213d;");
        Label d = new Label(detail);
        d.setWrapText(true);
        d.setStyle("-fx-text-fill: #64748b;");
        VBox form = new VBox(8);
        form.setPadding(new Insets(14));
        form.setMaxWidth(430);
        form.setStyle(
                "-fx-background-color: white;-fx-background-radius: 12;-fx-border-color: #e2e8f0;-fx-border-radius: 12;");
        form.getChildren().addAll(h, d);
        form.getChildren().addAll(fields);
        for (var field : fields) {
            if (field instanceof TextField || field instanceof PasswordField || field instanceof ComboBox<?>) {
                field.setStyle("-fx-pref-height: 34px;");
            }
        }
        for (var field : fields) {
            if (field instanceof Button b)
                b.setStyle(
                        "-fx-background-color: #2563eb;-fx-text-fill: white;-fx-font-weight: bold;-fx-pref-height: 36px;-fx-background-radius: 6;");
        }
        return form;
    }

    private void showMessage(Label label, String text, boolean success) {
        label.setText(text);
        label.setStyle(success ? "-fx-text-fill: #15803d;" : "-fx-text-fill: #b91c1c;");
    }

    private void showRegistrationMessage(Label pageMessage, Label formMessage, String text, boolean success) {
        showMessage(pageMessage, text, success);
        showMessage(formMessage, text, success);
    }

    private void showRegistrationResult(Label pageMessage, Label formMessage, String text, boolean success) {
        showRegistrationMessage(pageMessage, formMessage, text, success);
        if (!success) {
            showAlert("Account registration failed", text);
        }
    }

    private boolean isSuccess(String response) {
        try {
            int newline = response.indexOf('\n');
            if (newline < 0) return false;
            int status = Integer.parseInt(response.substring(0, newline));
            return status >= 200 && status < 300;
        } catch (Exception e) {
            return false;
        }
    }

    private String errorText(String response) {
        if (response.startsWith("ERROR:"))
            return "Could not connect to the server. Check that it is running and that the Server address is correct.";
        int status = 0;
        try {
            status = Integer.parseInt(response.substring(0, response.indexOf('\n')));
        } catch (Exception ignored) {
        }
        String body = response.contains("\n") ? response.substring(response.indexOf('\n') + 1) : response;
        var match = java.util.regex.Pattern.compile("\\\"(?:message|detail|title)\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"")
                .matcher(body);
        if (match.find())
            return match.group(1);
        match = java.util.regex.Pattern.compile("\\\"error\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").matcher(body);
        if (match.find()) {
            String serverError = match.group(1);
            if (status >= 500) {
                return "HTTP " + status + ": " + serverError + ". Check the server window for the cause.";
            }
            if (status == 0) return serverError;
        }
        return switch (status) {
            case 400 -> "Some information is missing or invalid. Check the fields and try again.";
            case 401 -> "Sign in failed or your session has expired. Check your username and password, then try again.";
            case 403 -> "You do not have permission to do that with this account.";
            case 404 -> "The requested item was not found. Check the ID and try again.";
            case 409 -> "That account or item already exists. Check the details and try again.";
            case 429 -> "There have been too many attempts. Wait a moment and try again.";
            default -> status >= 500 ? "HTTP " + status + ": the server could not process this request. Check the server window for the cause."
                    : "Something went wrong. Please check the details and try again.";
        };
    }

    private String responseText(String response) {
        if (response.startsWith("ERROR:"))
            return errorText(response);
        try {
            int status = Integer.parseInt(response.substring(0, response.indexOf('\n')));
            String body = response.substring(response.indexOf('\n') + 1);
            return status >= 400 ? errorText(response) : body;
        } catch (Exception e) {
            return "The server returned an unexpected response. Please try again.";
        }
    }

    private boolean isFailure(String response) {
        if (response.startsWith("ERROR:"))
            return true;
        try {
            return Integer.parseInt(response.substring(0, response.indexOf('\n'))) >= 400;
        } catch (Exception e) {
            return true;
        }
    }

    private void resetPassword(Label message) {
        TextInputDialog usernameDialog = new TextInputDialog();
        usernameDialog.setTitle("Forgot password");
        usernameDialog.setHeaderText("Request a password reset code");
        usernameDialog.setContentText("Account username:");
        usernameDialog.showAndWait().ifPresent(accountName -> {
            String account = accountName.trim();
            if (!AccountRules.validUsername(account)) {
                showMessage(message, "Enter a valid account username.", false);
                return;
            }
            String body = "{\"username\":\"" + escape(account) + "\"}";
            call(API_BASE, "POST", "/api/auth/password-reset/request", body, false)
                    .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                        if (!isSuccess(response)) {
                            showMessage(message, errorText(response), false);
                            return;
                        }
                        showMessage(message,
                                "If that username belongs to an account, a reset code was issued. Check the server terminal for the local code.",
                                true);
                        TextField code = new TextField();
                        code.setPromptText("6-digit reset code");
                        PasswordField next = new PasswordField();
                        next.setPromptText("New password (8+ characters)");
                        PasswordField confirm = new PasswordField();
                        confirm.setPromptText("Confirm new password");
                        GridPane fields = new GridPane();
                        fields.setHgap(8);
                        fields.setVgap(8);
                        fields.addRow(0, new Label("Code"), code);
                        fields.addRow(1, new Label("New password"), next);
                        fields.addRow(2, new Label("Confirm"), confirm);
                        Dialog<ButtonType> dialog = new Dialog<>();
                        dialog.setTitle("Reset password");
                        dialog.setHeaderText("Enter the code from the server terminal");
                        dialog.getDialogPane().setContent(fields);
                        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
                        dialog.showAndWait().filter(result -> result == ButtonType.OK).ifPresent(result -> {
                            if (code.getText().isBlank() || next.getText().isBlank() || confirm.getText().isBlank()) {
                                showMessage(message, "Complete the reset code and both password fields.", false);
                                return;
                            }
                            if (!AccountRules.validPassword(next.getText())) {
                                showMessage(message, "New password must contain at least 8 characters.", false);
                                return;
                            }
                            if (!next.getText().equals(confirm.getText())) {
                                showMessage(message, "The new passwords do not match.", false);
                                return;
                            }
                        String reset = "{\"username\":\"" + escape(account) + "\",\"code\":\"" + escape(code.getText())
                                    + "\",\"newPassword\":\"" + escape(next.getText()) + "\"}";
                            call(API_BASE, "POST", "/api/auth/password-reset/confirm", reset, false)
                                    .thenAccept(done -> javafx.application.Platform.runLater(() -> {
                                        if (isSuccess(done))
                                            showMessage(message,
                                                    "Password reset successfully. Sign in with your new password.",
                                                    true);
                                        else
                                            showMessage(message, errorText(done), false);
                                    }));
                        });
                    }));
        });
    }

    private void showRoleDashboard(VBox box, String base, String profileJson) {
        Stage window = (Stage) box.getScene().getWindow();
        window.setMinWidth(900);
        window.setMinHeight(620);
        window.setWidth(1120);
        window.setHeight(760);
        Map<String, Object> profile = jsonObject(profileJson);
        String role = String.valueOf(profile.getOrDefault("role", "STUDENT"));
        currentRole = role;
        String displayName = String.valueOf(profile.getOrDefault("fullName", profile.getOrDefault("username", user)));
        BorderPane layout = new BorderPane();
        layout.setStyle("-fx-background-color: #f3f6fb;");
        Label brand = new Label("DBU  /  CAMPUS CARE");
        brand.setStyle("-fx-font-size: 16px; -fx-font-weight: bold; -fx-text-fill: #2563eb;");
        Label signedIn = new Label(displayName + "  ·  " + role);
        signedIn.setStyle("-fx-font-size: 14px; -fx-text-fill: #475569;");
        HBox header = new HBox(14, brand, new Separator(javafx.geometry.Orientation.VERTICAL), signedIn);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(14, 18, 14, 18));
        header.setStyle("-fx-background-color: white; -fx-border-color: transparent transparent #dbe3ee transparent;");
        StackPane content = new StackPane();
        content.setPadding(new Insets(18));
        dashboardMessage = new Label(" ");
        dashboardMessage.setWrapText(true);
        VBox center = new VBox(10, dashboardMessage, content);
        VBox.setVgrow(content, Priority.ALWAYS);
        layout.setTop(header);
        layout.setCenter(center);
        VBox menu = new VBox(8);
        menu.setPadding(new Insets(16, 10, 16, 10));
        menu.setPrefWidth(205);
        menu.setStyle("-fx-background-color: linear-gradient(to bottom, #14213d, #0f172a); -fx-border-color: transparent #dbe3ee transparent transparent;");
        Label menuTitle = new Label("MENU");
        menuTitle.setStyle("-fx-text-fill: #cbd5e1; -fx-font-weight: bold;");
        menu.getChildren().add(menuTitle);
        Separator menuDivider = new Separator();
        menuDivider.setStyle("-fx-opacity: 0.35; -fx-border-color: #94a3b8;");
        menu.getChildren().add(menuDivider);
        addMenu(menu, "Overview", () -> showRequestList(content, base, role, true));
        if (role.equals("STUDENT") || role.equals("STAFF")) {
            addMenu(menu, "New request", () -> showNewRequest(content, base));
            addMenu(menu, "All requests", () -> showRequestList(content, base, role, false));
        } else if (role.equals("ADMIN")) {
            adminUndoButton = addMenu(menu, "Undo", () -> performAdminUndoRedo(content, base, "undo"));
            adminRedoButton = addMenu(menu, "Redo", () -> performAdminUndoRedo(content, base, "redo"));
            loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
            addMenu(menu, "New request", () -> showNewRequest(content, base));
            addMenu(menu, "Review queue", () -> showReviewQueue(content, base));
            addMenu(menu, "All requests", () -> showRequestList(content, base, role, false));
            addMenu(menu, "Assign technician", () -> showAssignment(content, base));
            addMenu(menu, "Verify completed work", () -> showVerificationQueue(content, base));
            addMenu(menu, "Summary reports", () -> showReport(content, base));
            addMenu(menu, "Technician roster", () -> showTechnicianRoster(content, base));
            addMenu(menu, "Add technician", () -> showCreateTechnician(content, base));
        } else if (role.equals("SUPERVISOR")) {
            addMenu(menu, "Review queue", () -> showReviewQueue(content, base));
            addMenu(menu, "All requests", () -> showRequestList(content, base, role, false));
            addMenu(menu, "Assign technician", () -> showAssignment(content, base));
            addMenu(menu, "Verify completed work", () -> showVerificationQueue(content, base));
            addMenu(menu, "Summary reports", () -> showReport(content, base));
        } else if (role.equals("TECHNICIAN")) {
            addMenu(menu, "New request", () -> showNewRequest(content, base));
            addMenu(menu, "All requests", () -> showRequestList(content, base, role, false));
            addMenu(menu, "Assigned work", () -> showRequestList(content, base, role, false, true));
        }
        addMenu(menu, "Notifications", () -> showNotifications(content, base));
        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        menu.getChildren().add(spacer);
        addMenu(menu, "Change password", () -> changePassword(base));
        signOutAction = () -> {
            user = null;
            pass = null;
            currentRole = null;
            adminUndoButton = null;
            adminRedoButton = null;
            clearSignInPassword();
            signInButton.setDisable(false);
            box.getChildren().setAll(authChildren);
            window.setMinWidth(430);
            window.setMinHeight(460);
            window.setWidth(480);
            window.setHeight(540);
        };
        addMenu(menu, "Sign out", () -> signOutAction.run());
        layout.setLeft(menu);
        box.setAlignment(Pos.TOP_LEFT);
        box.getChildren().setAll(layout);
        if (role.equals("TECHNICIAN")) showRequestList(content, base, role, false, true);
        else showRequestList(content, base, role, true);
    }

    private void changePassword(String base) {
        PasswordField current = new PasswordField();
        PasswordField next = new PasswordField();
        PasswordField confirm = new PasswordField();
        current.setPromptText("Current password");
        next.setPromptText("New password (8+ characters)");
        confirm.setPromptText("Confirm new password");
        GridPane fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(10);
        fields.addRow(0, new Label("Current password"), current);
        fields.addRow(1, new Label("New password"), next);
        fields.addRow(2, new Label("Confirm password"), confirm);
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Change password");
        dialog.setHeaderText("Update your account password");
        dialog.getDialogPane().setContent(fields);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.showAndWait().filter(result -> result == ButtonType.OK).ifPresent(result -> {
            if (current.getText().isBlank() || next.getText().isBlank() || confirm.getText().isBlank()) {
                setStatus("Complete all password fields.", false);
                return;
            }
            if (!AccountRules.validPassword(next.getText())) {
                setStatus("New password must contain at least 8 characters.", false);
                return;
            }
            if (!next.getText().equals(confirm.getText())) {
                setStatus("The new passwords do not match.", false);
                return;
            }
            String newPassword = next.getText();
            String body = jsonString(Map.of("currentPassword", current.getText(), "newPassword", newPassword));
            post(base, "/api/auth/password", body).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (isFailure(response)) {
                    setStatus(errorText(response), false);
                } else {
                    pass = newPassword;
                    setStatus("Password changed successfully.", true);
                    if ("ADMIN".equals(currentRole)) {
                        loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                    }
                }
            }));
        });
    }

    private Button addMenu(VBox menu, String name, Runnable action) {
        Button item = new Button(name);
        item.setMaxWidth(Double.MAX_VALUE);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setStyle("-fx-background-color: transparent; -fx-text-fill: #f8fafc; -fx-font-size: 13px; -fx-padding: 11 12 11 12; -fx-background-radius: 7;");
        item.setEffect(new DropShadow(7, Color.rgb(0, 0, 0, 0.18)));
        item.setOnMouseEntered(e -> item.setStyle("-fx-background-color: #263755; -fx-text-fill: white; -fx-font-size: 13px; -fx-padding: 11 12 11 12; -fx-background-radius: 7;"));
        item.setOnMouseExited(e -> item.setStyle("-fx-background-color: transparent; -fx-text-fill: #f8fafc; -fx-font-size: 13px; -fx-padding: 11 12 11 12; -fx-background-radius: 7;"));
        item.setOnAction(e -> action.run());
        menu.getChildren().add(item);
        return item;
    }

    private void loadAdminUndoRedoAvailability(String base, Button undo, Button redo) {
        if (undo == null || redo == null) return;
        get(base, "/api/admin/undo-redo").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) {
                undo.setDisable(true);
                redo.setDisable(true);
                setStatus(errorText(response), false);
                return;
            }
            Map<String, Object> availability = jsonObject(response);
            undo.setDisable(!Boolean.TRUE.equals(availability.get("canUndo")));
            redo.setDisable(!Boolean.TRUE.equals(availability.get("canRedo")));
            undo.setTooltip(new Tooltip("Undo " + availability.getOrDefault("undoLabel", "the latest admin action")));
            redo.setTooltip(new Tooltip("Redo " + availability.getOrDefault("redoLabel", "the last undone admin action")));
        }));
    }

    private void performAdminUndoRedo(StackPane content, String base, String action) {
        post(base, "/api/admin/" + action, "{}").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) {
                setStatus(errorText(response), false);
                loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                return;
            }
            Map<String, Object> result = jsonObject(response);
            String message = String.valueOf(result.getOrDefault("message", "Admin action updated."));
            if (Boolean.TRUE.equals(result.get("requiresReauthentication"))) {
                showAlert(action.equals("undo") ? "Password change undone" : "Password change redone",
                        message + "\n\nSign in again with the restored password.");
                if (signOutAction != null) signOutAction.run();
                return;
            }
            showRequestList(content, base, "ADMIN", true);
            showAlert(action.equals("undo") ? "Undo complete" : "Redo complete", message);
            loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
        }));
    }

    private void setDashboardContent(StackPane content, javafx.scene.Node node) {
        if (node instanceof VBox page) {
            page.setPadding(new Insets(20));
            page.setStyle("-fx-background-color: white; -fx-background-radius: 14; -fx-border-color: #e2e8f0; -fx-border-radius: 14;");
            page.setEffect(new DropShadow(18, Color.rgb(15, 23, 42, 0.10)));
        }
        if (node instanceof VBox) {
            content.getChildren().setAll(node);
        } else {
            StackPane card = new StackPane(node);
            card.setPadding(new Insets(8));
            card.setStyle("-fx-background-color: white; -fx-background-radius: 14; -fx-border-color: #e2e8f0; -fx-border-radius: 14;");
            card.setEffect(new DropShadow(18, Color.rgb(15, 23, 42, 0.10)));
            content.getChildren().setAll(card);
        }
    }

    private void showRequestList(StackPane content, String base, String role, boolean overview) {
        showRequestList(content, base, role, overview, false);
    }

    private void showRequestList(StackPane content, String base, String role, boolean overview, boolean assignedOnly) {
        String heading = overview ? "Overview" : assignedOnly ? "Assigned work" : "All maintenance requests";
        Label title = new Label(heading);
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #14213d;");
        Label hint = new Label("Select a request to view its history, status and available actions.");
        TableView<Map<String, Object>> table = requestTable();
        if (assignedOnly) addColumn(table, "Work instructions", "instructions");
        Button refresh = new Button("Refresh");
        refresh.setOnAction(e -> loadRequests(base, role, table, assignedOnly));
        FlowPane actions = new FlowPane(8, 8);
        Button details = new Button("View problem details");
        details.setOnAction(e -> withSelected(table, this::showRequestDetails));
        Button history = new Button("View history");
        history.setOnAction(e -> withSelected(table, row -> showHistory(base, row)));
        actions.getChildren().addAll(details, history);
        Button photos = new Button("View photos");
        photos.setOnAction(e -> withSelected(table, row -> showPhotos(base, row)));
        actions.getChildren().add(photos);
        if (role.equals("STUDENT") || role.equals("STAFF") || role.equals("ADMIN") || role.equals("TECHNICIAN")) {
            Button moreInfo = new Button("Submit requested information");
            moreInfo.setOnAction(e -> withSelected(table, row -> submitRequestedInfo(base, row, table, role)));
            actions.getChildren().add(moreInfo);
        }
        if (role.equals("TECHNICIAN") && assignedOnly) {
            Button accept = new Button("Accept assignment");
            Button reject = new Button("Reject assignment");
            Button start = new Button("Start work");
            Button hold = new Button("Put on hold");
            Button resume = new Button("Resume work");
            Button finish = new Button("Submit progress to admin");
            TextField note = new TextField();
            note.setPromptText("Work note / completion details");
            List<Button> workActions = List.of(accept, reject, start, hold, resume, finish);
            workActions.forEach(button -> button.setDisable(true));
            table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) -> {
                String status = row == null ? "" : String.valueOf(row.get("status"));
                accept.setDisable(!"ASSIGNED".equals(status));
                reject.setDisable(!"ASSIGNED".equals(status));
                start.setDisable(!"ACCEPTED".equals(status) && !"REOPENED".equals(status));
                hold.setDisable(!Set.of("ACCEPTED", "IN_PROGRESS").contains(status));
                resume.setDisable(!"ON_HOLD".equals(status));
                finish.setDisable(!"IN_PROGRESS".equals(status));
            });
            accept.setOnAction(e -> withSelected(table, row -> submitWorkAction(base, table, row, "ACCEPT", "", role)));
            reject.setOnAction(e -> requestWorkNote(table,
                    (row, reason) -> submitWorkAction(base, table, row, "REJECT", reason, role),
                    "Reject assignment", "Give a reason for rejecting this assignment."));
            start.setOnAction(e -> withSelected(table, row -> submitWorkAction(base, table, row, "START", note.getText(), role)));
            hold.setOnAction(e -> requestWorkNote(table,
                    (row, reason) -> submitWorkAction(base, table, row, "HOLD", reason, role),
                    "Put work on hold", "Explain why this work is on hold."));
            resume.setOnAction(e -> withSelected(table, row -> submitWorkAction(base, table, row, "RESUME", note.getText(), role)));
            finish.setOnAction(e -> requestWorkNote(table,
                    (row, description) -> submitWorkAction(base, table, row, "SUBMIT", description, role),
                    "Submit completion report", "Describe the completed repair. This report will be saved and sent to administrators and supervisors."));
            details.setText("View work plan");
            actions.getChildren().addAll(accept, reject, start, hold, resume, finish, note);
        } else if (role.equals("ADMIN")) {
            ComboBox<String> action = new ComboBox<>(FXCollections.observableArrayList("ACCEPT", "REJECT", "START", "HOLD", "RESUME", "SUBMIT"));
            action.setValue("ACCEPT");
            TextField note = new TextField();
            note.setPromptText("Reason required for REJECT or HOLD");
            Button apply = new Button("Update work status");
            apply.setOnAction(e -> withSelected(table, row -> {
                String id = String.valueOf(row.get("id"));
                String body = "{\"text\":\"" + escape(note.getText()) + "\"}";
                post(base, "/api/requests/" + id + "/progress?action=" + action.getValue(), body)
                        .thenAccept(r -> javafx.application.Platform.runLater(() -> {
                            setStatus(responseText(r), !isFailure(r));
                            if (!isFailure(r)) loadRequests(base, role, table, assignedOnly);
                        }));
            }));
            actions.getChildren().addAll(action, note, apply);
        }
        if (role.equals("ADMIN")) {
            actions.getChildren().add(adminRequestDeleteButton(base, table,
                    () -> loadRequests(base, role, table, assignedOnly)));
        } else if (role.equals("TECHNICIAN") && !assignedOnly) {
            actions.getChildren().add(technicianRequestDeleteButton(base, table,
                    () -> loadRequests(base, role, table, assignedOnly)));
        }
        VBox page = new VBox(10, title, hint, refresh, table, actions);
        VBox.setVgrow(table, Priority.ALWAYS);
        setDashboardContent(content, page);
        loadRequests(base, role, table, assignedOnly);
    }

    private Button adminRequestDeleteButton(String base, TableView<Map<String, Object>> table, Runnable reload) {
        Button delete = new Button("Delete selected request");
        delete.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) -> delete.setDisable(row == null));
        delete.setOnAction(e -> withSelected(table, row -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Delete " + row.get("requestNumber") + "? You can restore it with Undo.",
                    ButtonType.YES, ButtonType.CANCEL);
            confirm.setHeaderText("Delete request");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
            call(base, "DELETE", "/api/admin/requests/" + row.get("id"), null)
                    .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                        if (isFailure(response)) setStatus(errorText(response), false);
                        else {
                            setStatus("Request deleted. Use Undo to restore it.", true);
                            reload.run();
                            loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                        }
                    }));
        }));
        return delete;
    }

    private Button technicianRequestDeleteButton(String base, TableView<Map<String, Object>> table, Runnable reload) {
        Button delete = new Button("Delete my unassigned request");
        delete.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) ->
                delete.setDisable(!canTechnicianDeleteRequest(row)));
        delete.setOnAction(e -> withSelected(table, row -> {
            if (!canTechnicianDeleteRequest(row)) {
                setStatus("You can delete only your own request before it is approved or assigned.", false);
                return;
            }
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Delete your request " + row.get("requestNumber") + "? It will be removed from active lists.",
                    ButtonType.YES, ButtonType.CANCEL);
            confirm.setHeaderText("Delete your request");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
            call(base, "DELETE", "/api/requests/" + row.get("id"), null)
                    .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                        setStatus(isFailure(response) ? errorText(response) : "Your request was deleted.", !isFailure(response));
                        if (!isFailure(response)) reload.run();
                    }));
        }));
        return delete;
    }

    private boolean canTechnicianDeleteRequest(Map<String, Object> row) {
        if (row == null || user == null || !user.equalsIgnoreCase(String.valueOf(row.get("requester")))) return false;
        return Set.of("PENDING", "NEEDS_INFORMATION", "REJECTED").contains(String.valueOf(row.get("status")));
    }

    private TableView<Map<String, Object>> requestTable() {
        TableView<Map<String, Object>> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        addColumn(table, "Request #", "requestNumber");
        addColumn(table, "Title", "title");
        addColumn(table, "Requester", "requester");
        addColumn(table, "User ID", "requesterId");
        addColumn(table, "Building", "building");
        addColumn(table, "Room", "room");
        addColumn(table, "Category", "category");
        addColumn(table, "Status", "status");
        return table;
    }

    private void addColumn(TableView<Map<String, Object>> table, String heading, String key) {
        TableColumn<Map<String, Object>, String> column = new TableColumn<>(heading);
        column.setCellValueFactory(c -> new ReadOnlyStringWrapper(String.valueOf(c.getValue().getOrDefault(key, ""))));
        table.getColumns().add(column);
    }

    private void loadRequests(String base, String role, TableView<Map<String, Object>> table) {
        loadRequests(base, role, table, false);
    }

    private void loadRequests(String base, String role, TableView<Map<String, Object>> table, boolean assignedOnly) {
        get(base, "/api/requests").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String, Object>> rows = jsonList(response);
            if (assignedOnly) rows = rows.stream().filter(row -> user.equalsIgnoreCase(String.valueOf(row.get("technician")))).toList();
            table.setItems(FXCollections.observableArrayList(rows));
            setStatus("Loaded " + rows.size() + " request(s).", true);
        }));
    }

    private void showNewRequest(StackPane content, String base) {
        Label title = new Label("Submit maintenance request");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #14213d;");
        TextField issue = new TextField(); issue.setPromptText("Short issue title");
        ComboBox<String> building = new ComboBox<>(FXCollections.observableArrayList("Academic Block A", "Academic Block B", "Library", "Administration", "Student Residence", "Laboratory", "Dining Hall", "Other"));
        building.setPromptText("Select building"); building.setMaxWidth(Double.MAX_VALUE);
        TextField otherBuilding = new TextField(); otherBuilding.setPromptText("Building or area name"); otherBuilding.setVisible(false); otherBuilding.setManaged(false);
        building.valueProperty().addListener((o, old, value) -> { boolean other = "Other".equals(value); otherBuilding.setVisible(other); otherBuilding.setManaged(other); });
        TextField room = new TextField(); room.setPromptText("Room number / location");
        ComboBox<String> category = new ComboBox<>(FXCollections.observableArrayList("Electrical", "Plumbing", "Cleaning", "Furniture", "IT / Network", "HVAC", "Structural", "Other"));
        category.setPromptText("Select maintenance category"); category.setMaxWidth(Double.MAX_VALUE);
        TextField otherCategory = new TextField(); otherCategory.setPromptText("Maintenance category"); otherCategory.setVisible(false); otherCategory.setManaged(false);
        category.valueProperty().addListener((o, old, value) -> { boolean other = "Other".equals(value); otherCategory.setVisible(other); otherCategory.setManaged(other); });
        TextArea description = new TextArea(); description.setPromptText("Describe the problem and its impact"); description.setPrefRowCount(4); description.setWrapText(true);
        ComboBox<String> priority = new ComboBox<>(FXCollections.observableArrayList("NORMAL", "HIGH", "URGENT")); priority.setValue("NORMAL"); priority.setMaxWidth(Double.MAX_VALUE);
        Label photoLabel = new Label("No photos selected (up to 4, 5 MB each)");
        List<java.io.File> selectedPhotos = new ArrayList<>();
        Button choosePhotos = new Button("Choose problem photos");
        choosePhotos.setOnAction(e -> { javafx.stage.FileChooser picker = new javafx.stage.FileChooser(); picker.setTitle("Choose problem photos"); picker.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Image files", "*.jpg", "*.jpeg", "*.png", "*.gif")); List<java.io.File> files = picker.showOpenMultipleDialog(content.getScene().getWindow()); if (files != null) { if (files.size() > 4) { setStatus("Choose no more than 4 photos.", false); return; } if (files.stream().anyMatch(f -> f.length() > 5L * 1024 * 1024)) { setStatus("Each photo must be 5 MB or smaller.", false); return; } selectedPhotos.clear(); selectedPhotos.addAll(files); photoLabel.setText(files.size() + " photo(s) selected"); } });
        Button submit = new Button("Check duplicates and submit");
        submit.setOnAction(e -> {
            String b = "Other".equals(building.getValue()) ? otherBuilding.getText().trim() : building.getValue();
            String c = "Other".equals(category.getValue()) ? otherCategory.getText().trim() : category.getValue();
            if (issue.getText().isBlank() || description.getText().isBlank() || room.getText().isBlank() || b == null || b.isBlank() || c == null || c.isBlank()) { setStatus("Complete the title, building, room, category and description.", false); return; }
            if (issue.getText().trim().length() > 160 || description.getText().trim().length() > 4000) { setStatus("Title is limited to 160 characters and description to 4000 characters.", false); return; }
            Map<String, Object> request = Map.of("title", issue.getText().trim(), "description", description.getText().trim(), "building", b, "room", room.getText().trim(), "category", c, "priority", priority.getValue());
            setStatus("Checking for similar open requests...", true);
            post(base, "/api/requests/duplicates", jsonString(request)).thenAccept(check -> javafx.application.Platform.runLater(() -> {
                if (isFailure(check)) { setStatus(errorText(check), false); return; }
                List<Map<String, Object>> matches = jsonList(check);
                if (matches.isEmpty()) submitRequest(base, request, selectedPhotos);
                else {
                    String summary = matches.stream().map(m -> m.get("requestNumber") + " — " + m.get("title") + " (" + m.get("status") + ")").reduce((a, z) -> a + "\n" + z).orElse("");
                    Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Similar open requests were found:\n" + summary + "\n\nSubmit anyway?", ButtonType.YES, ButtonType.CANCEL);
                    confirm.setHeaderText("Possible duplicate");
                    if (confirm.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.YES) submitRequest(base, request, selectedPhotos);
                }
            }));
        });
        VBox form = new VBox(9, title, new Label("Issue title"), issue, new Label("Building"), building, otherBuilding, new Label("Room / location"), room, new Label("Maintenance category"), category, otherCategory, new Label("Priority"), priority, new Label("Description"), description, choosePhotos, photoLabel, submit);
        form.setPadding(new Insets(16)); form.setMaxWidth(720); form.setStyle("-fx-background-color: white; -fx-background-radius: 10;");
        setDashboardContent(content, new ScrollPane(form));
    }

    private void submitRequest(String base, Map<String, Object> request, List<java.io.File> photos) {
        post(base, "/api/requests", jsonString(request)).thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            Map<String, Object> created = jsonObject(response);
            long id = longNumber(String.valueOf(created.get("id")));
            if (photos.isEmpty()) { setStatus("Request " + created.get("requestNumber") + " submitted successfully.", true); return; }
            uploadPhotos(base, id, photos).thenAccept(upload -> javafx.application.Platform.runLater(() -> {
                if (isFailure(upload)) setStatus("Request submitted, but photo upload failed: " + errorText(upload), false);
                else setStatus("Request " + created.get("requestNumber") + " and " + photos.size() + " photo(s) submitted.", true);
            }));
        }));
    }

    private void showReviewQueue(StackPane content, String base) {
        Label title = new Label("Supervisor review queue"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        TableView<Map<String, Object>> table = requestTable();
        Button refresh = new Button("Refresh queue");
        refresh.setOnAction(e -> loadReviewRows(base, table));
        Button details = new Button("View request details"); details.setOnAction(e -> withSelected(table, row -> showRequestDetails(row)));
        Button history = new Button("View history"); history.setOnAction(e -> withSelected(table, row -> showHistory(base, row)));
        Button approve = new Button("Approve"); approve.setOnAction(e -> reviewSelected(base, table, "APPROVE", ""));
        Button reject = new Button("Reject"); reject.setOnAction(e -> askReviewReason(base, table, "REJECT", "Reason for rejection"));
        Button askInfo = new Button("Request more information"); askInfo.setOnAction(e -> askReviewReason(base, table, "REQUEST_INFORMATION", "What information is needed?"));
        HBox buttons = new HBox(8, refresh, details, history, approve, reject, askInfo);
        if ("ADMIN".equals(currentRole)) {
            buttons.getChildren().add(adminRequestDeleteButton(base, table, () -> loadReviewRows(base, table)));
        }
        VBox page = new VBox(10, title, new Label("Pending requests can be approved, rejected or returned to the requester."), table, buttons);
        VBox.setVgrow(table, Priority.ALWAYS); setDashboardContent(content, page); loadReviewRows(base, table);
    }

    private void loadReviewRows(String base, TableView<Map<String, Object>> table) {
        get(base, "/api/requests").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String, Object>> pending = jsonList(response).stream().filter(r -> "PENDING".equals(r.get("status"))).toList();
            table.setItems(FXCollections.observableArrayList(pending)); setStatus("" + pending.size() + " request(s) need review.", true);
        }));
    }

    private void askReviewReason(String base, TableView<Map<String, Object>> table, String action, String prompt) {
        withSelected(table, row -> { TextInputDialog dialog = new TextInputDialog(); dialog.setTitle("Review request"); dialog.setHeaderText(prompt); dialog.setContentText("Reason / instructions:"); dialog.showAndWait().ifPresent(reason -> { if (reason.isBlank()) { setStatus("Enter a reason or requested information.", false); return; } reviewSelected(base, table, action, reason.trim()); }); });
    }

    private void reviewSelected(String base, TableView<Map<String, Object>> table, String action, String reason) {
        withSelected(table, row -> {
            String body = jsonString(Map.of("action", action, "reason", reason));
            post(base, "/api/requests/" + row.get("id") + "/review-decision", body).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (isFailure(response)) setStatus(errorText(response), false);
                else { setStatus("Request " + row.get("requestNumber") + " updated: " + action + ".", true); loadReviewRows(base, table); }
            }));
        });
    }

    private void showAssignment(StackPane content, String base) {
        boolean administrator = "ADMIN".equals(currentRole);
        Label title = new Label("Assign maintenance requests"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        Label guidance = new Label(administrator
                ? "Select a pending request to approve and assign it, or assign an approved request. Choose a free technician with a matching skill."
                : "Approve pending requests in Review queue first. Then select an approved request and a free technician with a matching skill.");
        guidance.setWrapText(true);
        TableView<Map<String, Object>> table = requestTable();
        ComboBox<Map<String, Object>> technician = new ComboBox<>(); technician.setPromptText("Select technician"); technician.setMaxWidth(300);
        technician.setButtonCell(new ListCell<>() { @Override protected void updateItem(Map<String,Object> value, boolean empty) { super.updateItem(value, empty); setText(empty || value == null ? "Select technician" : String.valueOf(value.get("username"))); } });
        technician.setCellFactory(list -> new ListCell<>() { @Override protected void updateItem(Map<String,Object> value, boolean empty) { super.updateItem(value, empty); setText(empty || value == null ? null : value.get("username") + " - " + value.get("fullName") + " | " + value.get("skills") + " | " + value.get("availability") + " | active jobs: " + value.get("activeWorkload")); } });
        TextField instructions = new TextField(); instructions.setPromptText("Work instructions");
        Button assign = new Button("Assign selected request");
        assign.setDisable(true);
        Runnable updateAssignAvailability = () -> assign.setDisable(
                table.getSelectionModel().getSelectedItem() == null || technician.getValue() == null);
        table.getSelectionModel().selectedItemProperty().addListener((obs, previous, selected) -> {
            filterTechniciansForRequest(selected, technician);
            assign.setText(selected != null && "PENDING".equals(selected.get("status"))
                    ? "Approve and assign request" : "Assign selected request");
            updateAssignAvailability.run();
        });
        technician.valueProperty().addListener((obs, previous, selected) -> updateAssignAvailability.run());
        assign.setOnAction(e -> withSelected(table, row -> {
            Map<String,Object> selected = technician.getValue();
            if (selected == null) { setStatus("Select a technician.", false); return; }
            Map<String,Object> body = Map.of("technicianId", longNumber(String.valueOf(selected.get("id"))), "instructions", instructions.getText().trim());
            post(base, "/api/requests/" + row.get("id") + "/assign", jsonString(body)).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (isFailure(response)) setStatus(errorText(response), false);
                else {
                    boolean approvedNow = "PENDING".equals(row.get("status"));
                    setStatus((approvedNow ? "Pending request approved and assigned to " : "Request assigned to ")
                            + selected.get("username") + ". A notification was sent to the technician.", true);
                    loadAssignable(base, table);
                    loadTechnicians(base, technician, table);
                }
            }));
        }));
        Button refresh = new Button("Refresh"); refresh.setOnAction(e -> { loadAssignable(base, table); loadTechnicians(base, technician, table); });
        Button reviewPending = new Button("Open review queue");
        reviewPending.setOnAction(e -> showReviewQueue(content, base));
        HBox toolbar = new HBox(8, refresh, reviewPending);
        if (administrator) toolbar.getChildren().add(adminRequestDeleteButton(base, table, () -> loadAssignable(base, table)));
        VBox page = new VBox(10, title, guidance, toolbar, table, technician, instructions, assign);
        VBox.setVgrow(table, Priority.ALWAYS); setDashboardContent(content, page); loadAssignable(base, table); loadTechnicians(base, technician, table);
    }

    private void loadAssignable(String base, TableView<Map<String, Object>> table) {
        get(base, "/api/requests").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String,Object>> allRows = jsonList(response);
            List<Map<String,Object>> rows = allRows.stream().filter(r -> "APPROVED".equals(r.get("status"))
                    || "REOPENED".equals(r.get("status"))
                    || ("ADMIN".equals(currentRole) && "PENDING".equals(r.get("status")))).toList();
            long pending = allRows.stream().filter(r -> "PENDING".equals(r.get("status"))).count();
            table.setItems(FXCollections.observableArrayList(rows));
            setStatus(rows.size() + ("ADMIN".equals(currentRole)
                    ? " request(s) available to assign; " + pending + " pending request(s) will be approved when assigned."
                    : " request(s) ready for assignment. " + pending + " pending request(s) must be approved in Review queue first."), true);
        }));
    }

    private void loadTechnicians(String base, ComboBox<Map<String, Object>> control,
            TableView<Map<String, Object>> requestTable) {
        get(base, "/api/technicians").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String,Object>> free = jsonList(response).stream().filter(t -> Boolean.TRUE.equals(t.get("availableForAssignment"))).toList();
            control.setUserData(free);
            filterTechniciansForRequest(requestTable.getSelectionModel().getSelectedItem(), control);
            if (free.isEmpty()) setStatus("No free technicians are available. Check their skills and current assignments.", false);
        }));
    }

    @SuppressWarnings("unchecked")
    private void filterTechniciansForRequest(Map<String,Object> request, ComboBox<Map<String,Object>> control) {
        Object cached = control.getUserData();
        List<Map<String,Object>> free = cached instanceof List<?> values ? (List<Map<String,Object>>) values : List.of();
        if (request == null) { control.setItems(FXCollections.observableArrayList(free)); return; }
        String category = String.valueOf(request.get("category"));
        List<Map<String,Object>> qualified = free.stream().filter(t -> {
            Object skills = t.get("skills");
            if (!(skills instanceof Collection<?> values)) return false;
            return values.stream().map(String::valueOf).anyMatch(skill -> "general".equals(TechnicianSkills.key(skill)) || TechnicianSkills.key(skill).equals(TechnicianSkills.key(category)));
        }).toList();
        control.setValue(null);
        control.setItems(FXCollections.observableArrayList(qualified));
        if (qualified.isEmpty()) setStatus("No free technician has a skill matching " + category + ".", false);
    }

    private void showCreateTechnician(StackPane content, String base) {
        Label title = new Label("Add technician account");
        title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #14213d;");
        TextField fullName = new TextField(); fullName.setPromptText("Technician full name");
        TextField username = new TextField(); username.setPromptText("Technician ID (DBU1234567)");
        PasswordField password = new PasswordField(); password.setPromptText("Temporary password (8+ characters)");
        ComboBox<String> skillChoice = new ComboBox<>(FXCollections.observableArrayList("Electrical / Electrician", "Plumbing / Water work", "HVAC / Air conditioning", "Carpentry", "IT / Network", "Cleaning", "Structural", "General", "Other"));
        skillChoice.setPromptText("Select a trade skill"); skillChoice.setMaxWidth(Double.MAX_VALUE);
        TextField otherSkill = new TextField(); otherSkill.setPromptText("Enter another trade skill"); otherSkill.setVisible(false); otherSkill.setManaged(false);
        skillChoice.valueProperty().addListener((obs, old, selected) -> { boolean other = "Other".equals(selected); otherSkill.setVisible(other); otherSkill.setManaged(other); });
        var selectedSkills = FXCollections.<String>observableArrayList();
        ListView<String> skillList = new ListView<>(selectedSkills); skillList.setPrefHeight(90);
        Button addSkill = new Button("Add selected skill");
        addSkill.setOnAction(e -> {
            String selected = skillChoice.getValue();
            String value = "Other".equals(selected) ? otherSkill.getText().trim() : selected;
            if (value == null || value.isBlank()) { setStatus("Select or enter a technician skill first.", false); return; }
            if (!selectedSkills.contains(value)) selectedSkills.add(value);
            otherSkill.clear();
        });
        Button removeSkill = new Button("Remove selected skill");
        removeSkill.setOnAction(e -> { String selected = skillList.getSelectionModel().getSelectedItem(); if (selected != null) selectedSkills.remove(selected); });
        Label help = new Label("Use the technician's DBU ID (DBU/dbu followed by exactly 7 digits) as the sign-in username. The ID must be unique; assignments must match the selected skills."); help.setWrapText(true);
        Button create = new Button("Create technician");
        create.setOnAction(e -> {
            if (fullName.getText().isBlank()) { setStatus("Enter the technician's full name.", false); return; }
            if (!AccountRules.validUniversityId(username.getText().trim())) {
                setStatus("Technician ID must start with DBU and be followed by exactly 7 digits.", false); return;
            }
            if (!AccountRules.validPassword(password.getText())) {
                setStatus("Initial password must contain at least 8 characters.", false); return;
            }
            if (selectedSkills.isEmpty()) { setStatus("Add at least one technician skill.", false); return; }
            Map<String,Object> body = Map.of("fullName", fullName.getText().trim(), "username", username.getText().trim().toUpperCase(Locale.ROOT), "password", password.getText(), "skills", List.copyOf(selectedSkills));
            setStatus("Checking whether this technician ID is available...", true);
            post(base, "/api/admin/technicians", jsonString(body)).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (isFailure(response)) { setStatus(errorText(response), false); return; }
                String initialPassword = password.getText();
                String createdUsername = String.valueOf(jsonObject(response).getOrDefault("username", username.getText().trim()));
                password.clear(); setStatus("Technician account created. Share the username and temporary password with the technician.", true);
                showAlert("Technician account created",
                        "Sign-in username: " + createdUsername + "\nTemporary password: " + initialPassword
                                + "\n\nGive these credentials to the technician securely.");
            }));
        });
        VBox form = new VBox(10, title, new Label("Full name"), fullName, new Label("Technician ID (username)"), username, new Label("Initial password"), password, new Label("Choose technician skill"), skillChoice, otherSkill, addSkill, skillList, removeSkill, help, create);
        form.setPadding(new Insets(22)); form.setMaxWidth(680); setDashboardContent(content, new ScrollPane(form));
    }

    private void showTechnicianRoster(StackPane content, String base) {
        Label title = new Label("Technician roster and availability"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #14213d;");
        TableView<Map<String,Object>> table = new TableView<>(); table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        addColumn(table, "Username", "username"); addColumn(table, "Name", "fullName"); addColumn(table, "Skills", "skills");
        addColumn(table, "Availability", "availability"); addColumn(table, "Active jobs", "activeWorkload"); addColumn(table, "Free for work", "availableForAssignment");
        Button refresh = new Button("Refresh roster");
        refresh.setOnAction(e -> get(base, "/api/technicians").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String,Object>> technicians = jsonList(response); table.setItems(FXCollections.observableArrayList(technicians));
            setStatus(technicians.size() + " technician account(s). Availability is calculated from current assignments.", true);
        })));
        Button resetPassword = new Button("Reset selected technician password");
        resetPassword.setOnAction(e -> withSelected(table, row -> {
            PasswordField password = new PasswordField(); password.setPromptText("New password (8+ characters)");
            Dialog<ButtonType> dialog = new Dialog<>(); dialog.setTitle("Reset technician password"); dialog.setHeaderText("Set a new sign-in password for " + row.get("username"));
            dialog.getDialogPane().setContent(password); dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
            dialog.showAndWait().filter(result -> result == ButtonType.OK).ifPresent(result -> {
                if (!AccountRules.validPassword(password.getText())) { setStatus("Password must contain at least 8 characters.", false); return; }
                post(base, "/api/admin/technicians/" + row.get("id") + "/password", jsonString(Map.of("newPassword", password.getText()))).thenAccept(response -> javafx.application.Platform.runLater(() -> setStatus(isFailure(response) ? errorText(response) : "Technician password reset. Share the new password securely.", !isFailure(response))));
            });
        }));
        Button deleteTechnician = new Button("Delete selected technician");
        deleteTechnician.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) -> deleteTechnician.setDisable(row == null));
        deleteTechnician.setOnAction(e -> withSelected(table, row -> {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Delete technician account " + row.get("username") + "? The account will be deactivated and can be restored with Undo.",
                    ButtonType.YES, ButtonType.CANCEL);
            confirm.setHeaderText("Delete technician account");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
            call(base, "DELETE", "/api/admin/technicians/" + row.get("id"), null)
                    .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                        if (isFailure(response)) setStatus(errorText(response), false);
                        else {
                            setStatus("Technician account deleted. Use Undo to restore it.", true);
                            refresh.fire();
                            loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                        }
                    }));
        }));
        VBox page = new VBox(10, title, new Label("A technician with an active assignment is not offered another job."), new HBox(8, refresh, resetPassword, deleteTechnician), table);
        VBox.setVgrow(table, Priority.ALWAYS); setDashboardContent(content, page); refresh.fire();
    }

    private void showNotifications(StackPane content, String base) {
        Label title = new Label("Notifications"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold; -fx-text-fill: #14213d;");
        TableView<Map<String,Object>> table = new TableView<>(); table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        addColumn(table, "Request", "requestNumber");
        if ("TECHNICIAN".equals(currentRole)) {
            addColumn(table, "Location", "location");
            addColumn(table, "Problem", "problem");
        }
        addColumn(table, "Notification", "title"); addColumn(table, "Message", "message"); addColumn(table, "Created", "createdAt"); addColumn(table, "Read", "read");
        Runnable reload = () -> get(base, "/api/notifications").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String,Object>> rows = jsonList(response); table.setItems(FXCollections.observableArrayList(rows));
            long unread = rows.stream().filter(n -> Boolean.FALSE.equals(n.get("read"))).count(); setStatus(unread + " unread notification(s).", true);
        }));
        Button refresh = new Button("Refresh"); refresh.setOnAction(e -> reload.run());
        Button markRead = new Button("Mark selected as read");
        markRead.setOnAction(e -> withSelected(table, row -> post(base, "/api/notifications/" + row.get("id") + "/read", "{}").thenAccept(response -> javafx.application.Platform.runLater(() -> { setStatus(isFailure(response) ? errorText(response) : "Notification marked as read.", !isFailure(response)); reload.run(); }))));
        Button openRequest = new Button("Open related request");
        openRequest.setOnAction(e -> withSelected(table, row -> {
            long id = longNumber(String.valueOf(row.get("requestId")));
            if (id <= 0) { setStatus("This notification has no related request.", false); return; }
            get(base, "/api/requests/" + id).thenAccept(response -> javafx.application.Platform.runLater(() -> { if (isFailure(response)) setStatus(errorText(response), false); else showRequestDetails(jsonObject(response)); }));
        }));
        Button viewProgress = new Button("View progress");
        viewProgress.setOnAction(e -> withSelected(table, row -> {
            long id = longNumber(String.valueOf(row.get("requestId")));
            if (id <= 0) { setStatus("This notification has no related request.", false); return; }
            showHistory(base, Map.of("id", id, "requestNumber", String.valueOf(row.getOrDefault("requestNumber", ""))));
        }));
        Button deleteNotification = new Button("Delete selected notification");
        deleteNotification.setDisable(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) -> deleteNotification.setDisable(row == null));
        deleteNotification.setOnAction(e -> withSelected(table, row -> {
            String recoveryText = "ADMIN".equals(currentRole)
                    ? " You can restore it with Undo."
                    : " This action cannot be undone from your account.";
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Delete this notification from your list?" + recoveryText, ButtonType.YES, ButtonType.CANCEL);
            confirm.setHeaderText("Delete notification");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
            call(base, "DELETE", "/api/notifications/" + row.get("id"), null)
                    .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                        if (isFailure(response)) setStatus(errorText(response), false);
                        else {
                            setStatus("Notification deleted." + ("ADMIN".equals(currentRole) ? " Use Undo to restore it." : ""), true);
                            reload.run();
                            if ("ADMIN".equals(currentRole)) loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                        }
                    }));
        }));
        HBox actions = new HBox(8, markRead, openRequest, viewProgress, deleteNotification);
        if ("ADMIN".equals(currentRole)) {
            Button deleteRequest = new Button("Delete related request");
            deleteRequest.setDisable(true);
            table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, row) ->
                    deleteRequest.setDisable(row == null
                            || !"Work submitted for verification".equals(row.get("title"))));
            deleteRequest.setOnAction(e -> withSelected(table, row -> archiveRequestFromNotification(base, row, reload)));
            actions.getChildren().add(deleteRequest);
        }
        VBox page = new VBox(10, title, refresh, table, actions);
        VBox.setVgrow(table, Priority.ALWAYS); setDashboardContent(content, page); reload.run();
    }

    private void archiveRequestFromNotification(String base, Map<String, Object> notification, Runnable reload) {
        long id = longNumber(String.valueOf(notification.get("requestId")));
        if (id <= 0) { setStatus("This notification has no related request.", false); return; }
        String requestNumber = String.valueOf(notification.getOrDefault("requestNumber", "the related request"));
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete " + requestNumber + "? You can restore it with Undo.", ButtonType.YES, ButtonType.CANCEL);
        confirm.setTitle("Delete request");
        confirm.setHeaderText("Delete related request");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.YES) return;
        call(base, "DELETE", "/api/admin/requests/" + id, null)
                .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                    if (isFailure(response)) {
                        setStatus(errorText(response), false);
                    } else {
                        setStatus("Request deleted. Use Undo to restore it.", true);
                        reload.run();
                        loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton);
                    }
                }));
    }

    private void showVerificationQueue(StackPane content, String base) {
        Label title = new Label("Verify completed work"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        TableView<Map<String, Object>> table = requestTable();
        Button refresh = new Button("Refresh queue"); refresh.setOnAction(e -> loadVerificationRows(base, table));
        Button details = new Button("View details"); details.setOnAction(e -> withSelected(table, this::showRequestDetails));
        Button history = new Button("View history"); history.setOnAction(e -> withSelected(table, row -> showHistory(base, row)));
        Button approve = new Button("Verify complete");
        approve.setOnAction(e -> verificationDecision(base, table, true, ""));
        Button returnWork = new Button("Return for repair");
        returnWork.setOnAction(e -> withSelected(table, row -> {
            TextInputDialog dialog = new TextInputDialog(); dialog.setTitle("Return repair"); dialog.setHeaderText("Explain what still needs to be fixed"); dialog.setContentText("Reason:");
            dialog.showAndWait().ifPresent(reason -> { if (reason.isBlank()) { setStatus("A reason is required.", false); return; } verificationDecision(base, table, false, reason.trim()); });
        }));
        HBox actions = new HBox(8, refresh, details, history, approve, returnWork);
        if ("ADMIN".equals(currentRole)) {
            actions.getChildren().add(adminRequestDeleteButton(base, table, () -> loadVerificationRows(base, table)));
        }
        VBox page = new VBox(10, title, new Label("Review work submitted by technicians before marking it complete."), table, actions);
        VBox.setVgrow(table, Priority.ALWAYS); setDashboardContent(content, page); loadVerificationRows(base, table);
    }

    private void loadVerificationRows(String base, TableView<Map<String, Object>> table) {
        get(base, "/api/requests").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String,Object>> rows = jsonList(response).stream().filter(r -> "PENDING_VERIFICATION".equals(r.get("status"))).toList();
            table.setItems(FXCollections.observableArrayList(rows)); setStatus(rows.size() + " work item(s) need verification.", true);
        }));
    }

    private void verificationDecision(String base, TableView<Map<String, Object>> table, boolean approve, String reason) {
        withSelected(table, row -> {
            String body = jsonString(Map.of("approve", approve, "reason", reason));
            post(base, "/api/requests/" + row.get("id") + "/verify", body).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (isFailure(response)) setStatus(errorText(response), false);
                else { setStatus(approve ? "Work verified and marked complete." : "Work returned to the technician.", true); loadVerificationRows(base, table); }
            }));
        });
    }

    private void showReport(StackPane content, String base) {
        Label title = new Label("Maintenance summary report"); title.setStyle("-fx-font-size: 22px; -fx-font-weight: bold;");
        TextArea report = new TextArea(); report.setEditable(false); report.setWrapText(true);
        Button refresh = new Button("Refresh report"); refresh.setOnAction(e -> get(base, "/api/reports/summary").thenAccept(r -> javafx.application.Platform.runLater(() -> { if (isFailure(r)) setStatus(errorText(r), false); else report.setText(prettyJson(r)); })));
        VBox page = new VBox(10, title, refresh, report); VBox.setVgrow(report, Priority.ALWAYS); setDashboardContent(content, page); refresh.fire();
    }

    private void submitRequestedInfo(String base, Map<String, Object> row, TableView<Map<String, Object>> table, String role) {
        if (!"NEEDS_INFORMATION".equals(row.get("status"))) { setStatus("This request is not waiting for additional information.", false); return; }
        TextInputDialog dialog = new TextInputDialog(); dialog.setTitle("Add information"); dialog.setHeaderText("Provide the information requested by the supervisor"); dialog.setContentText("Additional information:");
        dialog.showAndWait().ifPresent(text -> { if (text.isBlank()) { setStatus("Enter the requested information.", false); return; } post(base, "/api/requests/" + row.get("id") + "/information", jsonString(Map.of("text", text.trim()))).thenAccept(r -> javafx.application.Platform.runLater(() -> { setStatus(isFailure(r) ? errorText(r) : "Information submitted. The request is back in the review queue.", !isFailure(r)); loadRequests(base, role, table); })); });
    }

    private void showRequestDetails(Map<String, Object> row) {
        String text = "Request: " + row.get("requestNumber") + "\nTitle: " + row.get("title") + "\nBuilding: " + row.get("building") + "\nRoom: " + row.get("room") + "\nCategory: " + row.get("category") + "\nPriority: " + row.get("priority") + "\nStatus: " + row.get("status") + "\nRequester: " + row.get("requester") + "\nTechnician: " + row.getOrDefault("technician", "") + "\nInstructions: " + row.getOrDefault("instructions", "") + "\n\nProblem description:\n" + row.get("description") + "\n\nReview note: " + row.getOrDefault("reviewNote", "") + "\nRejection reason: " + row.getOrDefault("rejectionReason", "");
        showAlert("Request details", text);
    }

    private void showHistory(String base, Map<String, Object> row) {
        get(base, "/api/requests/" + row.get("id") + "/history").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { showAlert("Request history", errorText(response)); return; }
            TableView<Map<String, Object>> table = new TableView<>();
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            addColumn(table, "User ID", "actorId");
            addColumn(table, "User", "actor");
            addColumn(table, "Role", "actorRole");
            addColumn(table, "Status", "status");
            addColumn(table, "Message / event", "note");
            addColumn(table, "Time", "createdAt");
            table.setItems(FXCollections.observableArrayList(jsonList(response)));
            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.setTitle("Request history");
            dialog.setHeaderText("Request " + row.get("requestNumber") + " · message author IDs are shown for accountability");
            dialog.getDialogPane().setContent(table);
            dialog.getDialogPane().setPrefSize(940, 480);
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            dialog.showAndWait();
        }));
    }

    private void showPhotos(String base, Map<String, Object> row) {
        get(base, "/api/requests/" + row.get("id") + "/photos").thenAccept(response -> javafx.application.Platform.runLater(() -> {
            if (isFailure(response)) { setStatus(errorText(response), false); return; }
            List<Map<String, Object>> photos = jsonList(response);
            if (photos.isEmpty()) { showAlert("Request photos", "No photographs are attached to this request."); return; }
            List<String> names = photos.stream().map(p -> String.valueOf(p.get("fileName"))).toList();
            ChoiceDialog<String> chooser = new ChoiceDialog<>(names.get(0), names); chooser.setTitle("Request photos"); chooser.setHeaderText("Choose a problem photograph");
            chooser.showAndWait().ifPresent(name -> photos.stream().filter(p -> name.equals(p.get("fileName"))).findFirst().ifPresent(p -> loadPhoto(base, row, p)));
        }));
    }

    private void loadPhoto(String base, Map<String, Object> row, Map<String, Object> photo) {
        String path = "/api/requests/" + row.get("id") + "/photos/" + photo.get("id");
        try {
            apiClient.getPhoto(base, path, user, pass).thenAccept(response -> javafx.application.Platform.runLater(() -> {
                if (response.statusCode() >= 400) {
                    String body = new String(response.body(), StandardCharsets.UTF_8);
                    setStatus("Could not load photo: "
                            + errorText(response.statusCode() + "\n" + body), false);
                    return;
                }
                Image decoded = new Image(new ByteArrayInputStream(response.body()));
                if (decoded.isError()) {
                    Throwable cause = decoded.getException();
                    setStatus("The server returned " + response.body().length
                            + " photo bytes, but JavaFX could not decode them"
                            + (cause == null ? "." : ": " + cause.getMessage()), false);
                    return;
                }
                ImageView image = new ImageView(decoded);
                image.setPreserveRatio(true);
                image.setSmooth(true);
                var screen = Screen.getPrimary().getVisualBounds();
                double width = Math.max(320, Math.min(640, screen.getWidth() * 0.5));
                double height = Math.max(280, Math.min(460, screen.getHeight() * 0.6));
                StackPane viewer = new StackPane(image);
                viewer.setPadding(new Insets(16));
                Stage window = new Stage();
                window.setTitle(String.valueOf(photo.get("fileName")));
                Scene scene = new Scene(viewer, width, height);
                image.fitWidthProperty().bind(scene.widthProperty().subtract(32));
                image.fitHeightProperty().bind(scene.heightProperty().subtract(32));
                window.setScene(scene);
                window.show();
            })).exceptionally(error -> {
                javafx.application.Platform.runLater(() -> setStatus("Could not load the photo.", false));
                return null;
            });
        } catch (Exception error) {
            setStatus("Could not load the photo.", false);
        }
    }

    private CompletableFuture<String> uploadPhotos(String base, long id, List<java.io.File> files) {
        return apiClient.uploadPhotos(base, id, files, user, pass);
    }

    private void requestWorkNote(TableView<Map<String, Object>> table,
            java.util.function.BiConsumer<Map<String, Object>, String> action, String title, String prompt) {
        withSelected(table, row -> {
            TextInputDialog dialog = new TextInputDialog();
            dialog.setTitle(title);
            dialog.setHeaderText(prompt);
            dialog.setContentText("Work note:");
            dialog.showAndWait().ifPresent(note -> {
                if (note.isBlank()) {
                    setStatus("Enter a note before continuing.", false);
                    return;
                }
                action.accept(row, note.trim());
            });
        });
    }

    private void submitWorkAction(String base, TableView<Map<String, Object>> table,
            Map<String, Object> row, String action, String note, String role) {
        String path = "/api/requests/" + row.get("id") + "/progress?action=" + action;
        post(base, path, jsonString(Map.of("text", note == null ? "" : note)))
                .thenAccept(response -> javafx.application.Platform.runLater(() -> {
                    String successMessage = action.equals("SUBMIT")
                            ? "Progress saved. Your completion report was sent to administrators and supervisors for verification."
                            : "Progress saved: " + action + ".";
                    setStatus(isFailure(response) ? errorText(response) : successMessage, !isFailure(response));
                    if (!isFailure(response)) loadRequests(base, role, table, true);
                }));
    }

    private void withSelected(TableView<Map<String, Object>> table, java.util.function.Consumer<Map<String, Object>> action) {
        Map<String, Object> row = table.getSelectionModel().getSelectedItem();
        if (row == null) { setStatus("Select a request first.", false); return; }
        action.accept(row);
    }

    private void setStatus(String text, boolean success) {
        if (dashboardMessage != null) { dashboardMessage.setText(text); dashboardMessage.setStyle(success ? "-fx-text-fill: #15803d;" : "-fx-text-fill: #b91c1c;"); }
    }

    private List<Map<String, Object>> jsonList(String response) {
        try { return mapper.readValue(response.substring(response.indexOf('\n') + 1), new TypeReference<List<Map<String, Object>>>() {}); }
        catch (Exception e) { return List.of(); }
    }

    private Map<String, Object> jsonObject(String response) {
        try { String body = response.contains("\n") ? response.substring(response.indexOf('\n') + 1) : response; return mapper.readValue(body, new TypeReference<Map<String, Object>>() {}); }
        catch (Exception e) { return Map.of(); }
    }

    private String jsonString(Object value) { try { return mapper.writeValueAsString(value); } catch (Exception e) { return "{}"; } }

    private String prettyJson(String response) { try { return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(mapper.readTree(response.substring(response.indexOf('\n') + 1))); } catch (Exception e) { return responseText(response); } }

    private void showAlert(String title, String text) { Alert alert = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK); alert.setTitle(title); alert.setHeaderText(null); alert.getDialogPane().setPrefWidth(540); alert.showAndWait(); }

    private CompletableFuture<String> get(String base, String path) {
        return call(base, "GET", path, null);
    }

    private CompletableFuture<String> post(String base, String path, String body) {
        CompletableFuture<String> response = call(base, "POST", path, body);
        if ("ADMIN".equals(currentRole) && !"/api/auth/password".equals(path)) {
            response.thenRun(() -> javafx.application.Platform.runLater(
                    () -> loadAdminUndoRedoAvailability(base, adminUndoButton, adminRedoButton)));
        }
        return response;
    }

    private CompletableFuture<String> call(String base, String method, String path, String body) {
        return call(base, method, path, body, true);
    }

    private CompletableFuture<String> call(String base, String method, String path, String body,
            boolean authenticated) {
        return apiClient.call(base, method, path, body, user, pass, authenticated);
    }
    private long longNumber(String s) {
        try { return Long.parseLong(s); } catch (Exception e) { return -1L; }
    }

    private String escape(String s) {
        if (s == null)
            return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }

    public static void main(String[] args) {
        launch(args);
    }
}
