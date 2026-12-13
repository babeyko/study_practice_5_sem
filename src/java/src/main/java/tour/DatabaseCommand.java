package tour;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

final class DatabaseCommand {
    static final String HELP = """
            Работа с PostgreSQL: java -jar target/virtual-tour.jar --db <команда>
              draft <объект> <оператор>            создать черновик
              match <объект>                       подобрать помещения
              load <тур> [панорамы.json]           создать сцены из БД или нового списка
              link <тур> <откуда> <куда> <метка>   связать две сцены по их ID
              check <тур>                          проверить достижимость
              publish <тур>                        выпустить версию
              show <тур>                           показать тур и его версии
            Параметры подключения: TOUR_DB_URL, TOUR_DB_USER, TOUR_DB_PASSWORD.""";

    private DatabaseCommand() {
    }

    static void run(String[] args) throws IOException {
        if (args.length == 1 || args[1].equals("--help")) {
            System.out.println(HELP);
            return;
        }
        boolean valid = switch (args[1]) {
            case "draft" -> args.length == 4;
            case "load" -> args.length == 3 || args.length == 4;
            case "link" -> args.length == 6;
            case "match", "check", "publish", "show" -> args.length == 3;
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException("Проверьте команду и аргументы.\n" + HELP);
        }
        List<Panorama.Upload> uploads = args[1].equals("load") && args.length == 4
                ? new TourJson().readUploads(Path.of(args[3])) : List.of();
        String url = System.getenv().getOrDefault("TOUR_DB_URL", "jdbc:postgresql://127.0.0.1:55432/virtual_tour");
        String user = System.getenv().getOrDefault("TOUR_DB_USER", "tour_app");
        String password = System.getenv("TOUR_DB_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Задайте переменную TOUR_DB_PASSWORD");
        }
        try (Connection db = DriverManager.getConnection(url, user, password)) {
            db.setAutoCommit(false);
            if (List.of("match", "check", "show").contains(args[1])) {
                db.setReadOnly(true);
                db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            }
            String message;
            try {
                message = execute(new DatabaseWorkflow(new TourRepository(db)), args, uploads);
                db.commit();
            } catch (SQLException | RuntimeException error) {
                db.rollback();
                throw error;
            }
            System.out.println(message);
        } catch (SQLException error) {
            throw new IOException(explain(error));
        }
    }

    private static String execute(DatabaseWorkflow workflow, String[] args, List<Panorama.Upload> uploads)
            throws SQLException {
        long id = id(args[2]);
        return switch (args[1]) {
            case "draft" -> "Создан черновик тура " + workflow.draft(id, id(args[3]));
            case "match" -> {
                var suggestions = workflow.match(id);
                StringBuilder text = new StringBuilder("Панорам: " + suggestions.size());
                for (var s : suggestions) {
                    text.append("\nПанорама ").append(s.panoramaId()).append(": ").append(s.status())
                            .append(", баллы: ").append(s.score());
                    if (s.roomId() != null) {
                        text.append(", помещение: ").append(s.roomId());
                    }
                    if (s.candidateRoomIds() != null) {
                        text.append(", кандидаты: ").append(s.candidateRoomIds());
                    }
                }
                yield text.toString();
            }
            case "load" -> scenes(workflow.load(id, uploads));
            case "link" -> "Добавлен переход " + workflow.link(id, id(args[3]), id(args[4]), args[5]);
            case "check" -> {
                workflow.check(id);
                yield "Тур " + id + " прошёл проверку. Все сцены достижимы.";
            }
            case "publish" -> "Опубликовано: " + workflow.publish(id);
            case "show" -> describe(workflow.show(id));
            default -> throw new IllegalArgumentException(HELP);
        };
    }

    private static String scenes(List<Scene> scenes) {
        StringBuilder text = new StringBuilder("Сцен: " + scenes.size());
        for (Scene s : scenes) {
            text.append("\nСцена ").append(s.sceneId()).append(" (").append(s.name())
                    .append("), панорама ").append(s.panoramaId()).append(", помещение: ")
                    .append(s.roomId() == null ? "не выбрано" : s.roomId());
            if (s.isStart()) {
                text.append(" [старт]");
            }
        }
        return text.toString();
    }

    private static String describe(DatabaseWorkflow.Details data) {
        Tour.Snapshot tour = data.tour();
        StringBuilder text = new StringBuilder("Тур ").append(tour.tourId()).append(", объект ")
                .append(tour.propertyId()).append(", оператор ").append(tour.operatorId())
                .append(", статус: ").append(tour.status()).append("\n").append(scenes(data.scenes()));
        for (Transition edge : data.transitions()) {
            text.append("\n").append(edge.fromSceneId()).append(" -> ").append(edge.toSceneId())
                    .append(" (").append(edge.label()).append(")");
        }
        for (TourVersion version : data.versions()) {
            text.append("\nВерсия ").append(version.versionNumber()).append(": ").append(version.url());
        }
        return text.toString();
    }

    private static long id(String value) {
        try {
            long id = Long.parseLong(value);
            if (id > 0) {
                return id;
            }
        } catch (NumberFormatException ignored) {
            // Для неверного формата и отрицательного ID выводим одну подсказку.
        }
        throw new IllegalArgumentException("ID должен быть положительным целым числом");
    }

    private static String explain(SQLException error) {
        String state = error.getSQLState();
        return switch (state == null ? "" : state) {
            case "23503" -> "Проверьте ID объекта, оператора или сцены";
            case "23505" -> "Повторяется адрес панорамы, переход или номер версии";
            case "23514", "23502" -> "Нарушены ограничения целостности данных";
            case "28P01", "28000" -> "Проверьте пользователя и пароль PostgreSQL";
            case "42P01" -> "Таблицы не найдены. Выполните schema.sql и seed.sql";
            default -> "Ошибка PostgreSQL (SQLSTATE " + state + "). Проверьте подключение и схему БД";
        };
    }
}
