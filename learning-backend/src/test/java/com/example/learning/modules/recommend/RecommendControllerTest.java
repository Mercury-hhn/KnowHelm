package com.example.learning.modules.recommend;

import com.example.learning.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class RecommendControllerTest extends AbstractIntegrationTest {

    @Test
    @WithMockUser(username = "1", authorities = "STUDENT")
    void homeRecommendations() throws Exception {
        mockMvc.perform(get("/api/recommend/home"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hot").isArray());
    }

    @Test
    @WithMockUser(username = "1", authorities = "STUDENT")
    void rerankKeepsCandidates() throws Exception {
        String payload = """
            {
              "scene": "recommend:home:personal",
              "candidates": [
                {
                  "id": 1,
                  "title": "Course A",
                  "description": "Mock",
                  "cover": null,
                  "tags": "java",
                  "enrollCount": 10,
                  "viewCount": 20,
                  "progress": null,
                  "favored": false,
                  "baseScore": 0.5,
                  "aiScore": null,
                  "aiReason": null,
                  "tagList": ["java"]
                }
              ]
            }
            """;
        mockMvc.perform(post("/api/ai/recommend/rerank").contentType(MediaType.APPLICATION_JSON).content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].id").value(1));
    }

}
