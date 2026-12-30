package de.starwit.service.impl;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import de.starwit.persistence.entity.ObservationAreaEntity;
import de.starwit.persistence.entity.PolygonEntity;
import de.starwit.persistence.repository.ObservationAreaRepository;
import de.starwit.service.dto.ObservatoryDto;
import de.starwit.service.dto.GeometryPointsDto;
import jakarta.transaction.Transactional;

@Service
public class ObservatoryService {

    private Logger log = LoggerFactory.getLogger(this.getClass());

    private URI observatoryUri;

    private RestClient restClient;

    @Autowired
    private ObservationAreaRepository observationAreaRepository;

    public ObservatoryService(@Value("${observatory.url}") URI configuredUri) {
        restClient = RestClient.create();
        // This is a workaround to make sure the URI ends in a "/", s.t. resolve() works
        // properly further down
        this.observatoryUri = URI.create(configuredUri.toString() + "/").resolve("");
    }

    @Async
    @Transactional
    public void triggerConfigurationSync() {
        // Delete all and write all configs again for now, because of robustness
        List<ObservationAreaEntity> allObservationAreas = observationAreaRepository.findAll();

        log.info("Syncing configuration.");

        try {
            ResponseEntity<Void> deleteResponse = restClient.delete()
                    .uri(observatoryUri.resolve("api/observation-job/all"))
                    .retrieve().toBodilessEntity();

            log.debug("Cleared observatory configuration: HTTP " + deleteResponse.getStatusCode());
        } catch (ResourceAccessException ex) {
            log.warn("Observatory is not reachable at {}, configuration has not been synced", observatoryUri);
            log.debug("Connection to observatory failed", ex);
            return;
        } catch (RestClientResponseException ex) {
            log.error("Could not clear existing jobs on observatory", ex);
            return;
        }

        for (ObservationAreaEntity observationArea : allObservationAreas) {
            sendConfig(observationArea);
        }

    }

    public void sendConfig(ObservationAreaEntity observationAreaEntity) {
        if (observationAreaEntity.getCamera() == null) {
            log.warn("Skipping observation area '" + observationAreaEntity.getName()
                    + "' during config sync, because it has no camera assigned");
            return;
        }
        for (PolygonEntity polygon : observationAreaEntity.getPolygon()) {
            try {
                ObservatoryDto dto = toObservatoryDto(observationAreaEntity, polygon);

                ResponseEntity<Void> postResponse = restClient.post()
                        .uri(observatoryUri.resolve("api/observation-job"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(dto)
                        .retrieve().toBodilessEntity();

                log.debug("Successfully sent configuration to observatory: HTTP " + postResponse.getStatusCode());
            } catch (IllegalGeometryException e) {
                log.error("Illegal geometry (needs to have either exactly 2 or more than 2 points)");
            } catch (ResourceAccessException ex) {
                log.warn("Observatory is not reachable at {}, region '{}' of observation area '{}' has not been synced",
                        observatoryUri, polygon.getName(), observationAreaEntity.getName());
                log.debug("Connection to observatory failed", ex);
            } catch (RestClientResponseException ex) {
                log.error("Could not send configuration to observatory", ex);
            }
        }
    }

    ObservatoryDto toObservatoryDto(ObservationAreaEntity observationAreaEntity, PolygonEntity polygonEntity)
            throws IllegalGeometryException {
        ObservatoryDto dbeDto = new ObservatoryDto();

        dbeDto.setName(polygonEntity.getName());
        dbeDto.setStreamKey(observationAreaEntity.getCamera().getSaeStreamKey());
        dbeDto.setDetectionClassId(2);
        dbeDto.setEnabled(true);
        if (polygonEntity != null && polygonEntity.getDirection() != null) {
            dbeDto.setDirection(polygonEntity.getDirection().toString());
        }
        dbeDto.setObservationAreaId(observationAreaEntity.getId());
        dbeDto.setClassification(polygonEntity.getClassification().getName());
        dbeDto.setGeoReferenced(observationAreaEntity.getGeoReferenced());
        dbeDto.setEnabled(observationAreaEntity.getProcessingEnabled());
        dbeDto.setCenterLongitude(observationAreaEntity.getCenterlongitude());
        dbeDto.setCenterLatitude(observationAreaEntity.getCenterlatitude());

        List<GeometryPointsDto> geometryPoints = new ArrayList<>();

        if (polygonEntity.getPoint().size() == 2) {

            if (polygonEntity.getClassification().getName().equalsIgnoreCase("flow")) {
                dbeDto.setType("FLOW");
            } else {
                dbeDto.setType("LINE_CROSSING");
            }
            geometryPoints.add(createGeometryPoint(polygonEntity, observationAreaEntity, 0));
            geometryPoints.add(createGeometryPoint(polygonEntity, observationAreaEntity, 1));

        } else if (polygonEntity.getPoint().size() > 2) {

            dbeDto.setType("AREA_OCCUPANCY");
            for (int i = 0; i < polygonEntity.getPoint().size(); i++) {
                geometryPoints.add(createGeometryPoint(polygonEntity, observationAreaEntity, i));
            }

        } else {
            throw new IllegalGeometryException();
        }

        dbeDto.setGeometryPoints(geometryPoints);

        return dbeDto;
    }

    private static GeometryPointsDto createGeometryPoint(PolygonEntity polygon, ObservationAreaEntity observationArea,
            int orderIdx) {
        GeometryPointsDto point = new GeometryPointsDto();
        point.setOrderIdx(orderIdx);

        BigDecimal xValue = polygon.getPoint().get(orderIdx).getXvalue();
        BigDecimal yValue = polygon.getPoint().get(orderIdx).getYvalue();
        BigDecimal xPixels = xValue.multiply(BigDecimal.valueOf(observationArea.getImageWidth()));
        BigDecimal yPixels = yValue.multiply(BigDecimal.valueOf(observationArea.getImageHeight()));

        if (observationArea.getGeoReferenced()) {
            point.setLatitude(
                    observationArea.getTopleftlatitude().add(observationArea.getDegreeperpixely().multiply(yPixels)));
            point.setLongitude(
                    observationArea.getTopleftlongitude().add(observationArea.getDegreeperpixelx().multiply(xPixels)));
        } else {
            point.setX(xValue.doubleValue());
            point.setY(yValue.doubleValue());
        }

        return point;
    }

    class IllegalGeometryException extends Exception {
    };
}
