package tour;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

final class DatabaseWorkflow {
    private final TourRepository store;
    private final RoomMatcher matcher = new RoomMatcher();
    private final TourGraph graph = new TourGraph();

    DatabaseWorkflow(TourRepository store) {
        this.store = store;
    }

    long draft(long propertyId, long operatorId) throws SQLException {
        return store.createDraft(propertyId, operatorId);
    }

    List<RoomMatcher.Suggestion> match(long propertyId) throws SQLException {
        List<Room> rooms = store.rooms(propertyId);
        return matcher.suggest(store.panoramas(propertyId), rooms);
    }

    private Tour.Snapshot editableDraft(long tourId) throws SQLException {
        Tour.Snapshot tour = store.tour(tourId, true);
        if (!"draft".equals(tour.status())) {
            throw new IllegalArgumentException("Изменять сцены и переходы можно только в черновике");
        }
        return tour;
    }

    List<Scene> load(long tourId, List<Panorama.Upload> uploads) throws SQLException {
        long propertyId = editableDraft(tourId).propertyId();
        if (!store.scenes(tourId).isEmpty()) {
            throw new IllegalArgumentException("У тура уже есть сцены");
        }
        List<Panorama> panoramas = new ArrayList<>();
        if (uploads.isEmpty()) {
            panoramas = store.panoramas(propertyId);
        } else {
            for (Panorama.Upload upload : uploads) {
                panoramas.add(store.addPanorama(propertyId, upload));
            }
        }
        if (panoramas.isEmpty()) {
            throw new IllegalArgumentException("Для тура нужна хотя бы одна панорама");
        }
        var suggestions = matcher.suggest(panoramas, store.rooms(propertyId));
        var rooms = TourWorkflow.selectedRooms(suggestions);
        List<Scene> scenes = new ArrayList<>();
        for (Panorama p : panoramas) {
            scenes.add(new Scene(null, tourId, rooms.get(p.panoramaId()), p.panoramaId(),
                    p.sceneName(), scenes.size() + 1, scenes.isEmpty()));
        }
        store.addScenes(scenes);
        return store.scenes(tourId);
    }

    long link(long tourId, long from, long to, String label) throws SQLException {
        editableDraft(tourId);
        if (from == to || label.isBlank()) {
            throw new IllegalArgumentException("Укажите две разные сцены и название перехода");
        }
        return store.addTransition(tourId, from, to, label);
    }

    void check(long tourId) throws SQLException {
        validate(store.tour(tourId, false));
    }

    private void validate(Tour.Snapshot tour) throws SQLException {
        List<Scene> scenes = store.scenes(tour.tourId());
        if (scenes.isEmpty()) {
            throw new IllegalArgumentException("В туре нет сцен");
        }
        long start = scenes.stream().filter(Scene::isStart).mapToLong(Scene::sceneId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Стартовая сцена не назначена"));
        TourGraph.Validation result = graph.validate(scenes, store.transitions(tour.tourId()),
                store.panoramas(tour.propertyId()), tour.tourId(), start);
        if (!result.ok()) {
            throw new IllegalArgumentException(String.join("; ", result.errors())
                    + ". Недостижимые сцены: " + result.unreachableSceneIds());
        }
    }

    String publish(long tourId) throws SQLException {
        // Блокировку тура удерживаем до фиксации версии и статуса.
        Tour.Snapshot tour = store.tour(tourId, true);
        validate(tour);
        long number = Tour.nextVersion(tourId, store.versions(tourId));
        String url = Tour.versionUrl(tourId, number);
        store.publish(tourId, number, url);
        return url;
    }

    Details show(long tourId) throws SQLException {
        return new Details(store.tour(tourId, false), store.scenes(tourId),
                store.transitions(tourId), store.versions(tourId));
    }

    record Details(Tour.Snapshot tour, List<Scene> scenes, List<Transition> transitions,
                   List<TourVersion> versions) {
    }
}
