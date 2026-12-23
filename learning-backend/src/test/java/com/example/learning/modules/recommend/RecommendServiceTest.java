package com.example.learning.modules.recommend;

import com.example.learning.modules.course.mapper.CourseMapper;
import com.example.learning.modules.learn.service.LearnService;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Empty-catalog unit coverage; SQL and authentication are covered by the HTTP PG test. */
class RecommendServiceTest {
    @Test
    void emptyCatalogAndNoFavoritesReturnHonestEmptyGroups() {
        CourseMapper mapper = mock(CourseMapper.class);
        LearnService learn = mock(LearnService.class);
        when(learn.favoriteCourseIds(1L)).thenReturn(Set.of());
        when(mapper.selectList(any())).thenReturn(List.of());

        var result = new RecommendService(mapper, learn).home(1L);

        assertThat(result).containsOnlyKeys("hot", "byTags", "latest", "personal");
        assertThat(result.values()).allSatisfy(group -> assertThat(group).isEmpty());
        assertThat(result.get("personal")).isSameAs(result.get("latest"));
    }
}
