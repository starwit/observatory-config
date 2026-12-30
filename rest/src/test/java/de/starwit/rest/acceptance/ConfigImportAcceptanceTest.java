package de.starwit.rest.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import de.starwit.persistence.TestcontainersConfiguration;
import de.starwit.service.impl.ObservatoryService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@Import(TestcontainersConfiguration.class)
public class ConfigImportAcceptanceTest {

    private static final String PATH = "/api/observationarea";

    private static final String CONFIG = """
            {
              "formatVersion": 1,
              "exportedAt": "2026-12-30T20:10:30Z",
              "classifications": [
                {"name": "import-used", "toolType": "line", "color": "#123456"},
                {"name": "import-unused", "toolType": "line", "color": "#654321"}
              ],
              "observationAreas": [
                {
                  "id": 4711, "name": "first", "saeStreamKey": "stream:import",
                  "recordingEnabled": true, "processingEnabled": true, "geoReferenced": true,
                  "centerlatitude": 52.5, "centerlongitude": 10.5,
                  "topleftlatitude": 52.6, "topleftlongitude": 10.4,
                  "degreeperpixelx": 0.001, "degreeperpixely": -0.001,
                  "imageWidth": 640, "imageHeight": 480,
                  "image": {"name": "picture", "type": "image/jpeg", "data": "AQIDBA=="},
                  "links": [{"name": "docs", "url": "https://example.com"}],
                  "regions": [
                    {"name": "area", "type": "polygon", "classification": "import-used", "open": false,
                     "direction": null, "points": [[0.9, 0.1], [0.1, 0.2], [0.5, 0.8], [0.3, 0.4]]},
                    {"name": "line", "type": "line", "classification": "import-used", "open": true,
                     "direction": "NE", "points": [[0.7, 0.7], [0.2, 0.3]]}
                  ]
                },
                {
                  "id": 4712, "name": "second", "saeStreamKey": "stream:import",
                  "geoReferenced": false, "links": [], "regions": []
                }
              ]
            }
            """;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private ObservatoryService observatoryService;

    private final JsonMapper mapper = new JsonMapper();

    @BeforeEach
    void cleanDatabase() {
        for (String table : new String[] { "point", "polygon", "image", "link", "observationarea", "camera" }) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("DELETE FROM classification WHERE name LIKE 'import-%'");
    }

    @Test
    void importedConfigurationEqualsExport() throws Exception {
        importConfig(CONFIG).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));

        JsonNode expected = mapper.readTree(CONFIG).get("observationAreas");
        JsonNode actual = export().get("observationAreas");
        assertThat(actual.size()).isEqualTo(2);

        JsonNode first = actual.get(0);
        assertThat(first.get("id").asLong()).isNotEqualTo(4711);
        assertThat(first.get("processingEnabled").asBoolean()).isFalse();
        assertThat(first.get("recordingEnabled").asBoolean()).isFalse();
        for (String field : new String[] { "name", "saeStreamKey", "geoReferenced", "imageWidth", "imageHeight",
                "image", "links" }) {
            assertThat(first.get(field)).as(field).isEqualTo(expected.get(0).get(field));
        }
        for (String field : new String[] { "centerlatitude", "centerlongitude", "topleftlatitude",
                "topleftlongitude", "degreeperpixelx", "degreeperpixely" }) {
            assertThat(first.get(field).asDouble()).as(field).isEqualTo(expected.get(0).get(field).asDouble());
        }
        for (int r = 0; r < 2; r++) {
            JsonNode region = first.get("regions").get(r);
            JsonNode expectedRegion = expected.get(0).get("regions").get(r);
            for (String field : new String[] { "name", "type", "classification", "open", "direction" }) {
                assertThat(region.get(field)).as(field).isEqualTo(expectedRegion.get(field));
            }
            assertThat(region.get("points").size()).isEqualTo(expectedRegion.get("points").size());
            for (int p = 0; p < region.get("points").size(); p++) {
                for (int axis = 0; axis < 2; axis++) {
                    assertThat(region.get("points").get(p).get(axis).asDouble())
                            .isEqualTo(expectedRegion.get("points").get(p).get(axis).asDouble());
                }
            }
        }
        verify(observatoryService, times(1)).triggerConfigurationSync();
    }

    @Test
    void repeatedImportCreatesNewAreasAndReusesSharedEntities() throws Exception {
        importConfig(CONFIG).andExpect(status().isOk());
        jdbc.update("UPDATE camera SET recording_enabled = true");
        jdbc.update("UPDATE observationarea SET processing_enabled = true");

        importConfig(CONFIG).andExpect(status().isOk());

        assertThat(count("observationarea")).isEqualTo(4);
        assertThat(count("observationarea WHERE processing_enabled")).isEqualTo(2);
        assertThat(count("image")).isEqualTo(2);
        assertThat(count("polygon")).isEqualTo(4);
        assertThat(count("camera")).isEqualTo(1);
        assertThat(count("camera WHERE recording_enabled")).isEqualTo(1);
        assertThat(count("classification WHERE name = 'import-used'")).isEqualTo(1);
        assertThat(count("classification WHERE name = 'import-unused'")).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "/formatVersion                                    | 2        | error.import.formatVersion",
            "/observationAreas                                 | []       | error.import.empty",
            "/observationAreas/1/name                          | \" \"    | error.import.invalidArea",
            "/observationAreas/0/imageWidth                    | null     | error.import.invalidArea",
            "/observationAreas/0/degreeperpixelx               | null     | error.import.invalidArea",
            "/observationAreas/0/links/0/url                   | null     | error.import.invalidArea",
            "/observationAreas/0/image/data                    | \"%%\"   | error.import.invalidImage",
            "/observationAreas/0/regions/1/name                | \"area\" | error.import.invalidRegion",
            "/observationAreas/0/regions/1/classification      | null     | error.import.invalidRegion",
            "/observationAreas/0/regions/1/classification      | \"nope\" | error.import.invalidRegion",
            "/observationAreas/0/regions/1/direction           | \"UP\"   | error.import.invalidRegion",
            "/observationAreas/0/regions/1/points              | [[0, 1]] | error.import.invalidRegion",
            "/observationAreas/0/regions/1/points/0            | [0.5]    | error.import.invalidRegion"
    })
    void invalidConfigurationIsRejected(String pointer, String value, String messageKey) throws Exception {
        importConfig(withValue(pointer, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.messageKey").value(messageKey));

        assertNothingImported();
    }

    @Test
    void failureInLaterAreaRollsBackEarlierAreas() throws Exception {
        importConfig(withValue("/observationAreas/1/centerlatitude", "1000")).andExpect(status().isBadRequest());

        assertNothingImported();
    }

    private void assertNothingImported() {
        assertThat(count("observationarea")).isZero();
        assertThat(count("camera")).isZero();
        assertThat(count("classification WHERE name LIKE 'import-%'")).isZero();
        verify(observatoryService, never()).triggerConfigurationSync();
    }

    private String withValue(String pointer, String value) {
        JsonNode root = mapper.readTree(CONFIG);
        int split = pointer.lastIndexOf('/');
        JsonNode parent = root.at(pointer.substring(0, split));
        String key = pointer.substring(split + 1);
        if (parent instanceof ObjectNode object) {
            object.set(key, mapper.readTree(value));
        } else {
            ((ArrayNode) parent).set(Integer.parseInt(key), mapper.readTree(value));
        }
        return root.toString();
    }

    private ResultActions importConfig(String json) throws Exception {
        return mvc.perform(post(PATH + "/import").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private JsonNode export() throws Exception {
        return mapper.readTree(mvc.perform(get(PATH + "/export")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private int count(String fromClause) {
        return jdbc.queryForObject("SELECT count(*) FROM " + fromClause, Integer.class);
    }
}
