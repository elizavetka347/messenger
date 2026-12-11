
package ru.sut.messenger.client;

import java.io.IOException;
import java.util.List;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.Protocol;

/**
 * Графический клиент мессенджера на JavaFX.
 * Предоставляет экран входа и регистрации, а также интерфейс чата
 * со списком лобби, участников и областью сообщений.
 */
public class MessengerApp extends Application {

    /**
     * Создаёт графический клиент мессенджера.
     */
    public MessengerApp() {
        super();
    }

    private static final Logger LOG = LogManager.getLogger(MessengerApp.class);

    private Stage stage;
    private ClientConnection connection;
    private String pendingLogin;
    private String pendingPassword;
    private boolean chatShown;

    private final ObservableList<String> lobbyItems = FXCollections.observableArrayList();
    private final ObservableList<String> userItems = FXCollections.observableArrayList();
    private final Label statusLabel = new Label();
    private final Label lobbyLabel = new Label("Лобби не выбрано");
    private final VBox messageContainer = new VBox(10);
    private ScrollPane messageScroll;
    private final ListView<String> lobbyList = new ListView<>(lobbyItems);

    /**
     * Создаёт главное окно и показывает экран входа.
     *
     * @param primaryStage главное окно JavaFX
     */
    @Override
    public void start(Stage primaryStage) {
        this.stage = primaryStage;
        stage.setTitle("Мессенджер");
        stage.setOnCloseRequest(e -> disconnect());
        showLoginScene();
        stage.show();
    }

    /**
     * Создаёт и отображает экран входа и регистрации пользователя.
     */
    private void showLoginScene() {
        chatShown = false;
        TextField hostField = new TextField("localhost");
        TextField portField = new TextField(String.valueOf(Protocol.DEFAULT_PORT));
        TextField loginField = new TextField();
        loginField.setPromptText("Логин");
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Пароль");
        Button loginButton = new Button("Войти");
        Button registerButton = new Button("Зарегистрироваться");
        hostField.getStyleClass().add("login-input");
        portField.getStyleClass().add("login-input");
        loginField.getStyleClass().add("login-input");
        passwordField.getStyleClass().add("login-input");

        loginButton.getStyleClass().add("login-button");
        registerButton.getStyleClass().add("register-button");
        loginButton.setOnAction(e -> connectAndAuthenticate(hostField.getText(), portField.getText(),
                loginField.getText(), passwordField.getText(), false));
        registerButton.setOnAction(e -> connectAndAuthenticate(hostField.getText(), portField.getText(),
                loginField.getText(), passwordField.getText(), true));

        Label title = new Label("MINT");
        title.getStyleClass().add("login-title");

        Label subtitle = new Label("Ваше пространство для общения");
        subtitle.getStyleClass().add("login-subtitle");

        Label serverLabel = new Label("Сервер");
        Label portLabel = new Label("Порт");
        Label accountLabel = new Label("Учетная запись");

        serverLabel.getStyleClass().add("login-label");
        portLabel.getStyleClass().add("login-label");
        accountLabel.getStyleClass().add("login-label");

        VBox root = new VBox(10,
                title,
                subtitle,
                serverLabel, hostField,
                portLabel, portField,
                accountLabel, loginField,
                passwordField,
                new HBox(8, loginButton, registerButton),
                statusLabel
        );
        root.getStyleClass().add("login-root");
        root.setPadding(new Insets(16));
        Scene scene = new Scene(root, 400, 440);
        scene.getStylesheets().add(
                getClass().getResource("/css/style.css").toExternalForm()
        );
        stage.setScene(scene);
    }

    /**
     * Создаёт и отображает основной экран чата со списками лобби и участников.
     */
    private void showChatScene() {
        chatShown = true;
        userItems.clear();
        lobbyLabel.setText("Лобби не выбрано");
        initMessageArea();

        BorderPane root = new BorderPane();
        root.getStyleClass().add("chat-root");
        root.setTop(buildHeader());
        root.setLeft(buildLobbyPanel());
        root.setRight(buildUserPanel());
        root.setCenter(messageScroll);
        root.setBottom(buildInputBar());

        Scene scene = new Scene(root, 900, 600);
        scene.getStylesheets().add(
                getClass().getResource("/css/style.css").toExternalForm()
        );
        stage.setScene(scene);
    }

    /**
     * Очищает и настраивает область отображения сообщений с прокруткой.
     */
    private void initMessageArea() {
        messageContainer.getChildren().clear();
        messageContainer.setFillWidth(true);
        messageContainer.getStyleClass().add("message-container");

        messageScroll = new ScrollPane(messageContainer);
        messageScroll.setFitToWidth(true);
        messageScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        messageScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        messageScroll.getStyleClass().add("message-scroll");
    }

    /**
     * Создаёт верхнюю панель с названием лобби и кнопкой выхода.
     *
     * @return верхняя панель окна чата
     */
    private HBox buildHeader() {
        Button exitButton = new Button("Выйти");
        exitButton.setOnAction(e -> {
            disconnect();
            showLoginScene();
        });

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox top = new HBox(8, lobbyLabel, spacer, exitButton);
        top.getStyleClass().add("chat-header");
        lobbyLabel.getStyleClass().add("chat-title");
        top.setPadding(new Insets(8));
        return top;
    }

    /**
     * Создаёт левую панель со списком доступных лобби и кнопками управления.
     *
     * @return левая панель окна чата
     */
    private VBox buildLobbyPanel() {
        Button refreshButton = new Button("Обновить");
        refreshButton.setOnAction(e -> send(Message.of(Protocol.LOBBIES)));

        Button joinButton = new Button("Войти в лобби");
        joinButton.setOnAction(e -> joinSelectedLobby());
        lobbyList.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2) {
                joinSelectedLobby();
            }
        });

        Button leaveButton = new Button("Покинуть лобби");
        leaveButton.setOnAction(e -> send(Message.of(Protocol.LEAVE)));

        VBox left = new VBox(6, new Label("Доступные лобби"),
                lobbyList, refreshButton, joinButton, leaveButton);
        left.getStyleClass().add("side-panel");
        lobbyList.getStyleClass().add("lobby-list");
        left.setPadding(new Insets(8));
        left.setPrefWidth(180);
        return left;
    }

    /**
     * Создаёт правую панель со списком участников текущего лобби.
     *
     * @return правая панель окна чата
     */
    private VBox buildUserPanel() {
        ListView<String> userList = new ListView<>(userItems);
        VBox right = new VBox(6, new Label("Участники"), userList);
        right.getStyleClass().add("side-panel");
        right.setPadding(new Insets(8));
        right.setPrefWidth(150);
        return right;
    }

    /**
     * Создаёт нижнюю панель с полем ввода и кнопкой отправки сообщения.
     *
     * @return нижняя панель окна чата
     */
    private HBox buildInputBar() {
        TextField input = new TextField();
        input.getStyleClass().add("message-input");
        input.setPromptText("Введите сообщение");
        HBox.setHgrow(input, Priority.ALWAYS);

        Button sendButton = new Button("Отправить");
        sendButton.getStyleClass().add("send-button");
        Runnable sendAction = () -> {
            String text = input.getText();
            if (!text.isBlank()) {
                send(Message.of(Protocol.MSG, text));
                input.clear();
            }
        };
        input.setOnAction(e -> sendAction.run());
        sendButton.setOnAction(e -> sendAction.run());

        HBox bottom = new HBox(8, input, sendButton);
        bottom.setPadding(new Insets(8));
        return bottom;
    }

    /**
     * Подключается к серверу и выполняет вход или регистрацию пользователя.
     *
     * @param host адрес сервера
     * @param portText номер порта в виде строки
     * @param login логин пользователя
     * @param password пароль пользователя
     * @param register true для регистрации, false для входа
     */
    private void connectAndAuthenticate(String host, String portText, String login, String password,
                                        boolean register) {
        int port;
        try {
            port = Integer.parseInt(portText.trim());
        } catch (NumberFormatException e) {
            statusLabel.setText("Порт должен быть числом");
            return;
        }
        if (login.isBlank() || password.isEmpty()) {
            statusLabel.setText("Введите логин и пароль");
            return;
        }
        statusLabel.setText("Подключение...");
        pendingLogin = login.trim();
        pendingPassword = password;
        Thread t = new Thread(() -> {
            try {
                disconnect();
                connection = new ClientConnection(this::onServerMessage, this::onConnectionClosed);
                connection.connect(host.trim(), port);
                connection.send(Message.of(register ? Protocol.REGISTER : Protocol.LOGIN,
                        pendingLogin, pendingPassword));
            } catch (IOException e) {
                LOG.warn("Не удалось подключиться", e);
                Platform.runLater(() -> statusLabel.setText("Ошибка подключения: " + e.getMessage()));
            }
        }, "connect");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Передаёт полученное от сервера сообщение для обработки в JavaFX-потоке.
     *
     * @param m полученное сообщение
     */
    private void onServerMessage(Message m) {
        Platform.runLater(() -> handleMessage(m));
    }

    /**
     * Обрабатывает команды и события, полученные от сервера.
     *
     * @param m сообщение сервера
     */
    private void handleMessage(Message m) {
        List<String> a = m.args();
        switch (m.command()) {
            case Protocol.OK -> handleOk(a);
            case Protocol.ERR -> showError(a.size() > 1 ? a.get(1) : "Ошибка");
            case Protocol.LOBBIES -> lobbyItems.setAll(a);
            case Protocol.USERS -> userItems.setAll(a.subList(1, a.size()));
            case Protocol.MSG -> appendChatMessage(a.get(1), a.get(2), a.get(3));
            case Protocol.SYS -> {
                appendLine("* " + a.get(1));
                send(Message.of(Protocol.USERS));
            }
            default -> LOG.debug("Необработанное сообщение {}", m.command());
        }
    }

    /**
     * Обрабатывает подтверждения успешного выполнения команд.
     *
     * @param a аргументы ответа сервера
     */
    private void handleOk(List<String> a) {
        switch (a.get(0)) {
            case Protocol.REGISTER -> send(Message.of(Protocol.LOGIN, pendingLogin, pendingPassword));
            case Protocol.LOGIN -> {
                showChatScene();
                send(Message.of(Protocol.LOBBIES));
            }
            case Protocol.JOIN -> {
                lobbyLabel.setText("Лобби: " + a.get(1));
                messageContainer.getChildren().clear();
                send(Message.of(Protocol.USERS));
            }
            case Protocol.LEAVE -> {
                lobbyLabel.setText("Лобби не выбрано");
                userItems.clear();
            }
            default -> LOG.debug("OK {}", a.get(0));
        }
    }

    /**
     * Выполняет вход в выбранное пользователем лобби.
     */
    private void joinSelectedLobby() {
        String lobby = lobbyList.getSelectionModel().getSelectedItem();
        if (lobby == null) {
            appendLine("! Выберите лобби в списке слева");
            return;
        }
        send(Message.of(Protocol.JOIN, lobby));
    }

    /**
     * Отправляет сообщение серверу и обрабатывает ошибки отправки.
     *
     * @param m сообщение для отправки
     */
    private void send(Message m) {
        try {
            if (connection == null) {
                throw new IOException("Нет соединения с сервером");
            }
            connection.send(m);
        } catch (IOException e) {
            showError("Не удалось отправить: " + e.getMessage());
        }
    }

    /**
     * Отображает ошибку на экране входа или в окне чата.
     *
     * @param text текст ошибки
     */
    private void showError(String text) {
        if (chatShown) {
            appendLine("! " + text);
        } else {
            statusLabel.setText(text);
        }
    }

    /**
     * Добавляет сообщение пользователя в область чата.
     *
     * @param sender имя отправителя
     * @param time время отправки сообщения
     * @param text текст сообщения
     */
    private void appendChatMessage(String sender, String time, String text) {
        Label avatar = new Label(
                sender == null || sender.isBlank()
                        ? "?"
                        : sender.substring(0, 1).toUpperCase()
        );
        avatar.getStyleClass().add("message-avatar");

        Label senderLabel = new Label(sender);
        senderLabel.getStyleClass().add("message-sender");

        Label timeLabel = new Label(time);
        timeLabel.getStyleClass().add("message-time");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox messageHeader = new HBox(8, senderLabel, spacer, timeLabel);

        Label textLabel = new Label(text);
        textLabel.setWrapText(true);
        textLabel.setMaxWidth(480);
        textLabel.getStyleClass().add("message-text");

        VBox bubble = new VBox(6, messageHeader, textLabel);
        bubble.getStyleClass().add("message-bubble");

        HBox messageRow = new HBox(10);
        messageRow.setMaxWidth(Double.MAX_VALUE);
        messageRow.getStyleClass().add("message-row");

        boolean ownMessage = sender.equalsIgnoreCase(pendingLogin);

        if (ownMessage) {
            messageRow.getStyleClass().add("own-message");
            messageRow.getChildren().addAll(bubble, avatar);
        } else {
            messageRow.getStyleClass().add("other-message");
            messageRow.getChildren().addAll(avatar, bubble);
        }

        messageContainer.getChildren().add(messageRow);

        Platform.runLater(() -> messageScroll.setVvalue(1.0));
    }

    /**
     * Добавляет системную или информационную строку в область чата.
     *
     * @param line текст строки
     */
    private void appendLine(String line) {
        Label messageText = new Label(line);
        messageText.setWrapText(true);
        messageText.setMaxWidth(520);
        messageText.getStyleClass().add("message-bubble");

        HBox messageRow = new HBox(messageText);
        messageRow.setMaxWidth(Double.MAX_VALUE);
        messageRow.getStyleClass().add("message-row");

        if (pendingLogin != null && line.contains(pendingLogin + ": ")) {
            messageRow.getStyleClass().add("own-message");
        } else {
            messageRow.getStyleClass().add("other-message");
        }

        messageContainer.getChildren().add(messageRow);
        messageScroll.setVvalue(1.0);
    }

    /**
     * Обрабатывает закрытие соединения с сервером.
     */
    private void onConnectionClosed() {
        Platform.runLater(() -> {
            if (chatShown) {
                showLoginScene();
            }
            statusLabel.setText("Соединение с сервером закрыто");
        });
    }

    /**
     * Завершает соединение с сервером и освобождает используемые ресурсы.
     */
    private void disconnect() {
        if (connection != null) {
            try {
                connection.send(Message.of(Protocol.QUIT));
            } catch (IOException e) {
                LOG.debug("QUIT не отправлен", e);
            }
            connection.close();
            connection = null;
        }
    }
}
