package ch.ergon.arciphant.example

import ch.ergon.arciphant.example.course.domain.CourseFixtures
import ch.ergon.arciphant.example.exam.domain.ExamFixtures
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * The tests of the bundle have access to the test fixtures of all bundled modules.
 */
class OnlineLearningPlatformFixturesTest {

    @Test
    fun `it should combine the fixtures of several modules consistently`() {
        val course = CourseFixtures.anyCourse
        val exam = ExamFixtures.anyExam

        assertThat(exam.courseId).isEqualTo(course.id)
        assertThat(exam.disciplineId).isEqualTo(course.disciplineId)
    }

}
