export const SORT_COLUMN = Object.freeze({
    NAME: "name",
    COORDINATES: "coordinates",
    PROCESSING: "processing",
    STREAM_KEY: "streamKey",
    LAST_MESSAGE: "lastMessage"
});

export function formatCoordinates(area) {
    if (area.centerlatitude == null || area.centerlongitude == null) {
        return "";
    }
    return `${area.centerlatitude}, ${area.centerlongitude}`;
}

function sortValue(area, column, lastMessageTimestamps) {
    switch (column) {
        case SORT_COLUMN.COORDINATES:
            // coordinates are sorted by latitude only
            return area.centerlatitude;
        case SORT_COLUMN.PROCESSING:
            return area.processingEnabled ? 1 : 0;
        case SORT_COLUMN.STREAM_KEY:
            return area.saeStreamKey;
        case SORT_COLUMN.LAST_MESSAGE:
            return lastMessageTimestamps[area.saeStreamKey];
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

export function sortAreas(areas, column, direction, lastMessageTimestamps = {}) {
    const factor = direction === "desc" ? -1 : 1;
    return [...areas].sort((a, b) => {
        const valueA = sortValue(a, column, lastMessageTimestamps);
        const valueB = sortValue(b, column, lastMessageTimestamps);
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
 * getStatusText returns the (translated) processing status of an area,
 * getLastMessageText the formatted time of its last message.
 */
export function filterAreas(areas, searchText, getStatusText, getLastMessageText) {
    const search = searchText.trim().toLowerCase();
    if (search === "") {
        return areas;
    }
    return areas.filter(area => [
        area.name,
        formatCoordinates(area),
        getStatusText(area),
        area.saeStreamKey,
        getLastMessageText(area),
        ...(area.links ?? []).map(link => link.name)
    ].some(value => value?.toLowerCase().includes(search)));
}
