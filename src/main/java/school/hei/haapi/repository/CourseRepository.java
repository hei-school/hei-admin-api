package school.hei.haapi.repository;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import school.hei.haapi.endpoint.rest.model.StudentLevel;
import school.hei.haapi.model.Course;

@Repository
public interface CourseRepository extends JpaRepository<Course, String> {
  boolean existsByCode(String code);

  List<Course> findAllByCodeIn(Collection<String> codes);

  Course getCourseById(String id);

  List<Course> getByStudentLevel(StudentLevel studentLevel);
}
