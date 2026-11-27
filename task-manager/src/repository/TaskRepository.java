package repository;

import model.Task;
import java.util.List;
import java.util.Optional;

public interface TaskRepository {
    /** Inserts (id == 0 gets a new id) or replaces (existing id). Returns the stored task. */
    Task save(Task task);
    Optional<Task> findById(int id);
    List<Task> findAll();
    boolean delete(int id);
}
