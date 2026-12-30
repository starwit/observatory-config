package de.starwit.service.impl;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.starwit.persistence.entity.CameraEntity;
import de.starwit.persistence.entity.ClassificationEntity;
import de.starwit.persistence.entity.ImageEntity;
import de.starwit.persistence.entity.LinkEntity;
import de.starwit.persistence.entity.ObservationAreaEntity;
import de.starwit.persistence.entity.PointEntity;
import de.starwit.persistence.entity.PolygonEntity;
import de.starwit.persistence.enums.DirectionEnum;
import de.starwit.persistence.exception.NotificationException;
import de.starwit.persistence.repository.CameraRepository;
import de.starwit.service.dto.ConfigExportDto;
import de.starwit.service.dto.ConfigExportDto.ClassificationExport;
import de.starwit.service.dto.ConfigExportDto.ImageExport;
import de.starwit.service.dto.ConfigExportDto.LinkExport;
import de.starwit.service.dto.ConfigExportDto.ObservationAreaExport;
import de.starwit.service.dto.ConfigExportDto.RegionExport;

/**
 * Imports observation area configurations written by {@link ConfigExportService}.
 * Names of observation areas are not unique, so existing areas are never
 * overwritten: ids are ignored and every imported area is created anew. Only
 * cameras (by stream key) and classifications (by name) are shared with
 * existing configurations.
 */
@Service
public class ConfigImportService {

    @Autowired
    private ObservationAreaService observationAreaService;

    @Autowired
    private ClassificationService classificationService;

    @Autowired
    private CameraRepository cameraRepository;

    /**
     * Creates all observation areas of the given configuration, or none if any of
     * them is invalid. Processing is disabled for imported areas, because an area
     * imported next to its original would otherwise count the same stream twice.
     *
     * @return ids of the created observation areas, in the order of the given areas
     */
    @Transactional(rollbackFor = Exception.class)
    public List<Long> importConfig(ConfigExportDto config) throws NotificationException {
        if (config.formatVersion() != ConfigExportDto.FORMAT_VERSION) {
            throw new NotificationException("error.import.formatVersion",
                    "Unsupported format version " + config.formatVersion() + ".");
        }
        List<ObservationAreaExport> areas = nullToEmpty(config.observationAreas());
        if (areas.isEmpty()) {
            throw new NotificationException("error.import.empty", "No observation areas to import.");
        }

        Map<String, ClassificationEntity> classifications = new HashMap<>();
        classificationService.findAll().forEach(c -> classifications.putIfAbsent(c.getName(), c));

        // flushing each area also makes its new camera visible to the following areas
        List<Long> createdIds = new ArrayList<>();
        for (ObservationAreaExport area : areas) {
            ObservationAreaEntity entity = toEntity(area, config, classifications);
            createdIds.add(observationAreaService.saveAndFlush(entity).getId());
        }
        return createdIds;
    }

    private ObservationAreaEntity toEntity(ObservationAreaExport area, ConfigExportDto config,
            Map<String, ClassificationEntity> classifications) throws NotificationException {
        if (area == null || isBlank(area.name())) {
            throw new NotificationException("error.import.invalidArea", "Observation area without a name.");
        }
        validateGeometryContext(area);

        ObservationAreaEntity entity = new ObservationAreaEntity();
        entity.setName(area.name());
        entity.setProcessingEnabled(false);
        entity.setGeoReferenced(Boolean.TRUE.equals(area.geoReferenced()));
        entity.setCenterlatitude(area.centerlatitude());
        entity.setCenterlongitude(area.centerlongitude());
        entity.setTopleftlatitude(area.topleftlatitude());
        entity.setTopleftlongitude(area.topleftlongitude());
        entity.setDegreeperpixelx(area.degreeperpixelx());
        entity.setDegreeperpixely(area.degreeperpixely());
        entity.setImageWidth(area.imageWidth());
        entity.setImageHeight(area.imageHeight());
        entity.setCamera(findOrCreateCamera(area.saeStreamKey()));
        addImage(entity, area.image());

        for (LinkExport link : nullToEmpty(area.links())) {
            if (link == null || isBlank(link.name()) || isBlank(link.url())) {
                throw new NotificationException("error.import.invalidArea",
                        "Observation area '" + area.name() + "' has a link without name or URL.");
            }
            LinkEntity linkEntity = new LinkEntity();
            linkEntity.setName(link.name());
            linkEntity.setUrl(link.url());
            entity.addToLinks(linkEntity);
        }

        Set<String> regionNames = new HashSet<>();
        for (RegionExport region : nullToEmpty(area.regions())) {
            if (region == null || region.name() == null || !regionNames.add(region.name())) {
                throw invalidRegion(area, region, "name is missing or not unique");
            }
            entity.addToPolygons(toPolygon(area, region, config, classifications));
        }
        return entity;
    }

    /**
     * Regions are converted to pixel or geo coordinates when jobs are synchronized,
     * which fails for all areas if one of them lacks the required values.
     */
    private void validateGeometryContext(ObservationAreaExport area) throws NotificationException {
        if (nullToEmpty(area.regions()).isEmpty()) {
            return;
        }
        boolean complete = area.imageWidth() != null && area.imageHeight() != null;
        if (Boolean.TRUE.equals(area.geoReferenced())) {
            complete = complete && area.topleftlatitude() != null && area.topleftlongitude() != null
                    && area.degreeperpixelx() != null && area.degreeperpixely() != null;
        }
        if (!complete) {
            throw new NotificationException("error.import.invalidArea", "Observation area '" + area.name()
                    + "' has regions, but image size or geo reference is incomplete.");
        }
    }

    private CameraEntity findOrCreateCamera(String saeStreamKey) {
        if (isBlank(saeStreamKey)) {
            return null;
        }
        CameraEntity existing = cameraRepository.findBySaeStreamKey(saeStreamKey);
        // recording stays off for new cameras, it has to be started explicitly
        return existing != null ? existing : cameraRepository.saveAndFlush(new CameraEntity(saeStreamKey));
    }

    private void addImage(ObservationAreaEntity entity, ImageExport image) throws NotificationException {
        if (image == null) {
            return;
        }
        byte[] data;
        try {
            data = Base64.getDecoder().decode(Objects.requireNonNullElse(image.data(), ""));
        } catch (IllegalArgumentException e) {
            data = new byte[0];
        }
        if (data.length == 0) {
            throw new NotificationException("error.import.invalidImage",
                    "Image of observation area '" + entity.getName() + "' cannot be decoded.");
        }
        ImageEntity imageEntity = new ImageEntity();
        imageEntity.setName(isBlank(image.name()) ? entity.getName() : image.name());
        imageEntity.setType(image.type());
        imageEntity.setData(data);
        imageEntity.setObservationArea(entity);
        entity.setImage(imageEntity);
    }

    private PolygonEntity toPolygon(ObservationAreaExport area, RegionExport region, ConfigExportDto config,
            Map<String, ClassificationEntity> classifications) throws NotificationException {
        PolygonEntity polygon = new PolygonEntity();
        polygon.setName(region.name());
        polygon.setOpen(region.open());
        polygon.setDirection(toDirection(area, region));
        polygon.setClassification(findOrCreateClassification(area, region, config, classifications));

        List<List<BigDecimal>> points = nullToEmpty(region.points());
        if (points.size() < 2) {
            throw invalidRegion(area, region, "at least two points are required");
        }
        // points are persisted in list order, which is the drawing order
        for (List<BigDecimal> point : points) {
            if (point == null || point.size() != 2 || point.get(0) == null || point.get(1) == null) {
                throw invalidRegion(area, region, "points need an x and a y value");
            }
            PointEntity pointEntity = new PointEntity();
            pointEntity.setXvalue(clamp(point.get(0)));
            pointEntity.setYvalue(clamp(point.get(1)));
            polygon.addToPoints(pointEntity);
        }
        return polygon;
    }

    private DirectionEnum toDirection(ObservationAreaExport area, RegionExport region) throws NotificationException {
        if (region.direction() == null) {
            return null;
        }
        return Arrays.stream(DirectionEnum.values())
                .filter(d -> d.name().equals(region.direction()))
                .findFirst()
                .orElseThrow(() -> invalidRegion(area, region, "unknown direction " + region.direction()));
    }

    private ClassificationEntity findOrCreateClassification(ObservationAreaExport area, RegionExport region,
            ConfigExportDto config, Map<String, ClassificationEntity> classifications) throws NotificationException {
        ClassificationEntity existing = classifications.get(region.classification());
        if (existing != null) {
            return existing;
        }
        ClassificationExport definition = nullToEmpty(config.classifications()).stream()
                .filter(c -> c != null && !isBlank(c.name()) && c.name().equals(region.classification()))
                .findFirst()
                .orElseThrow(() -> invalidRegion(area, region, "unknown classification " + region.classification()));
        if (isBlank(definition.toolType()) || isBlank(definition.color())) {
            throw invalidRegion(area, region, "incomplete classification " + region.classification());
        }
        ClassificationEntity created = new ClassificationEntity();
        created.setName(definition.name());
        created.setToolType(definition.toolType());
        created.setColor(definition.color());
        created = classificationService.saveOrUpdate(created);
        classifications.put(created.getName(), created);
        return created;
    }

    private static NotificationException invalidRegion(ObservationAreaExport area, RegionExport region,
            String reason) {
        return new NotificationException("error.import.invalidRegion", "Region '"
                + (region == null ? null : region.name()) + "' of observation area '" + area.name() + "': "
                + reason + ".");
    }

    private static BigDecimal clamp(BigDecimal value) {
        return value.max(BigDecimal.ZERO).min(BigDecimal.ONE);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
