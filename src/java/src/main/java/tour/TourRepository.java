package tour;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

final class TourRepository {
    private final Connection connection;

    TourRepository(Connection connection) {
        this.connection = connection;
    }

    long createDraft(long propertyId, long operatorId) throws SQLException {
        return id("""
                INSERT INTO tour (property_id, operator_id)
                VALUES (?, ?) RETURNING tour_id
                """, propertyId, operatorId);
    }

    Tour.Snapshot tour(long id, boolean lock) throws SQLException {
        String sql = "SELECT tour_id, property_id, operator_id, status FROM tour WHERE tour_id = ?";
        List<Tour.Snapshot> tours = query(lock ? sql + " FOR UPDATE" : sql,
                r -> new Tour.Snapshot(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4)), id);
        if (tours.isEmpty()) {
            throw new IllegalArgumentException("Тур " + id + " не найден");
        }
        return tours.get(0);
    }

    List<Room> rooms(long propertyId) throws SQLException {
        if (query("SELECT property_id FROM property WHERE property_id = ?", r -> r.getLong(1), propertyId).isEmpty()) {
            throw new IllegalArgumentException("Объект " + propertyId + " не найден");
        }
        return query("""
                SELECT r.room_id, r.name,
                       ARRAY(SELECT s.name FROM room_synonym s WHERE s.room_id = r.room_id ORDER BY s.name)
                FROM room r WHERE r.property_id = ? ORDER BY r.room_id
                """, r -> new Room(r.getLong(1), propertyId, r.getString(2),
                        List.of((String[]) r.getArray(3).getArray())), propertyId);
    }

    List<Panorama> panoramas(long propertyId) throws SQLException {
        return query("""
                SELECT panorama_id, file_name, room_hint FROM panorama
                WHERE property_id = ? ORDER BY panorama_id
                """, r -> Panorama.create(r.getLong(1), propertyId, r.getString(2), r.getString(3)), propertyId);
    }

    Panorama addPanorama(long propertyId, Panorama.Upload file) throws SQLException {
        long panoramaId = id("""
                INSERT INTO panorama (property_id, file_name, file_uri, room_hint)
                VALUES (?, ?, ?, ?) RETURNING panorama_id
                """, propertyId, file.fileName(), file.fileUri(), file.roomHint());
        return Panorama.create(panoramaId, propertyId, file.fileName(), file.roomHint());
    }

    List<Scene> scenes(long tourId) throws SQLException {
        return query("""
                SELECT scene_id, room_id, panorama_id, name, order_index, is_start
                FROM scene WHERE tour_id = ? ORDER BY order_index
                """, r -> new Scene(r.getLong(1), tourId, r.getObject(2, Long.class), r.getLong(3),
                        r.getString(4), r.getInt(5), r.getBoolean(6)), tourId);
    }

    void addScenes(List<Scene> scenes) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO scene (tour_id, room_id, panorama_id, name, order_index, is_start)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            for (Scene scene : scenes) {
                insert.setLong(1, scene.tourId());
                insert.setObject(2, scene.roomId());
                insert.setLong(3, scene.panoramaId());
                insert.setString(4, scene.name());
                insert.setInt(5, scene.orderIndex());
                insert.setBoolean(6, scene.isStart());
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    List<Transition> transitions(long tourId) throws SQLException {
        return query("""
                SELECT e.transition_id, e.from_scene_id, e.to_scene_id, e.label
                FROM scene_transition e JOIN scene s ON s.scene_id = e.from_scene_id
                WHERE s.tour_id = ? ORDER BY e.transition_id
                """, r -> new Transition(r.getLong(1), tourId, r.getLong(2), r.getLong(3), r.getString(4)), tourId);
    }

    long addTransition(long tourId, long from, long to, String label) throws SQLException {
        List<Long> ids = query("""
                INSERT INTO scene_transition (from_scene_id, to_scene_id, label)
                SELECT a.scene_id, b.scene_id, ? FROM scene a JOIN scene b ON a.tour_id = b.tour_id
                WHERE a.tour_id = ? AND a.scene_id = ? AND b.scene_id = ?
                RETURNING transition_id
                """, r -> r.getLong(1), label, tourId, from, to);
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("Обе сцены должны принадлежать туру " + tourId);
        }
        return ids.get(0);
    }

    List<TourVersion> versions(long tourId) throws SQLException {
        return query("""
                SELECT version_id, version_number, url, published_at
                FROM tour_version WHERE tour_id = ? ORDER BY version_number
                """, r -> new TourVersion(r.getLong(1), tourId, r.getLong(2), r.getString(3),
                        r.getString(4)), tourId);
    }

    void publish(long tourId, long number, String url) throws SQLException {
        id("INSERT INTO tour_version (tour_id, version_number, url) VALUES (?, ?, ?) RETURNING version_id",
                tourId, number, url);
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE tour SET status = 'published' WHERE tour_id = ?")) {
            update.setLong(1, tourId);
            if (update.executeUpdate() != 1) {
                throw new SQLException("Тур не найден при публикации");
            }
        }
    }

    private long id(String sql, Object... parameters) throws SQLException {
        return query(sql, r -> r.getLong(1), parameters).get(0);
    }

    private <T> List<T> query(String sql, RowReader<T> reader, Object... parameters) throws SQLException {
        List<T> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(reader.read(result));
                }
            }
        }
        return rows;
    }

    @FunctionalInterface
    private interface RowReader<T> {
        T read(ResultSet row) throws SQLException;
    }
}
