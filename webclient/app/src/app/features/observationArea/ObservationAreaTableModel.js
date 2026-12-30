export const SORT_COLUMN = Object.freeze({
    NAME: "name",
    COORDINATES: "coordinates",
    PROCESSING: "processing",
    STREAM_KEY: "streamKey"
});

export function formatCoordinates(area) {
    if (area.centerlatitude == null || area.centerlongitude == null) {
        return "";
    }
    return `${area.centerlatitude}, ${area.centerlongitude}`;
}

function sortValue(area, column) {
    switch (column) {
        case SORT_COLUMN.COORDINATES:
            // coordinates are sorted by latitude only
            return area.centerlatitude;
        case SORT_COLUMN.PROCESSING:
            return area.processingEnabled ? 1 : 0;
        case SORT_COLUMN.STREAM_KEY:
            return area.saeStreamKey;
        default:
            return area.name;
    }
}

function compareValues(a, b) {
    if (typeof a === "number" && typeof b === "number") {
        return a - b;
    }
    return String(a).localeCompare(String(b), undefined, {numeric: true, sensitivity: "base"});
}

export function sortAreas(areas, column, direction) {
    const factor = direction === "desc" ? -1 : 1;
    return [...areas].sort((a, b) => {
        const valueA = sortValue(a, column);
        const valueB = sortValue(b, column);
        const emptyA = valueA == null || valueA === "";
        const emptyB = valueB == null || valueB === "";
        // entries without a value stay at the end, regardless of the sort direction
        if (emptyA || emptyB) {
            return emptyA - emptyB;
        }
        return factor * compareValues(valueA, valueB);
    });
}

/**
 * Case-insensitive search over everything that is visible in the table.
 * getStatusText returns the (translated) processing status of an area.
 */
export function filterAreas(areas, searchText, getStatusText) {
    const search = searchText.trim().toLowerCase();
    if (search === "") {
        return areas;
    }
    return areas.filter(area => [
        area.name,
        formatCoordinates(area),
        getStatusText(area),
        area.saeStreamKey,
        ...(area.links ?? []).map(link => link.name)
    ].some(value => value?.toLowerCase().includes(search)));
}
