import {FilterList} from "@mui/icons-material";
import {
    Box,
    Button,
    Chip,
    Paper,
    Popover,
    Stack,
    Table,
    TableBody,
    TableCell,
    TableContainer,
    TableHead,
    TableRow,
    TableSortLabel,
    TextField
} from "@mui/material";
import PropTypes from "prop-types";
import {useState} from "react";
import {useTranslation} from "react-i18next";
import useLastMessageTimestamps from "../../commons/liveData/useLastMessageTimestamps";
import ObservationAreaLinksMenu from "./ObservationAreaLinksMenu";
import {filterAreas, formatCoordinates, SORT_COLUMN, sortAreas} from "./ObservationAreaTableModel";

const SORTABLE_COLUMNS = [
    {id: SORT_COLUMN.NAME, label: "observationAreas.table.name"},
    {id: SORT_COLUMN.COORDINATES, label: "observationAreas.table.coordinates"},
    {id: SORT_COLUMN.PROCESSING, label: "observationAreas.table.processing"},
    {id: SORT_COLUMN.STREAM_KEY, label: "observationArea.saeStreamKey"},
    {id: SORT_COLUMN.LAST_MESSAGE, label: "observationAreas.table.lastMessage"}
];

function ObservationAreaTable(props) {
    const {observationAreas, onRowClick} = props;
    const {t, i18n} = useTranslation();
    const lastMessageTimestamps = useLastMessageTimestamps();
    const [sort, setSort] = useState({column: SORT_COLUMN.NAME, direction: "asc"});
    const [searchText, setSearchText] = useState("");
    const [filterAnchor, setFilterAnchor] = useState(null);

    const filterActive = searchText.trim() !== "";
    const visibleAreas = sortAreas(
        filterAreas(observationAreas, searchText, getStatusText, getLastMessageText),
        sort.column,
        sort.direction,
        lastMessageTimestamps
    );

    function getStatusText(area) {
        return area.processingEnabled ? t("button.tracking") : t("button.notTracking");
    }

    function getLastMessageText(area) {
        const timestamp = lastMessageTimestamps[area.saeStreamKey];
        if (timestamp == null) {
            return "";
        }
        return new Date(timestamp).toLocaleString(i18n.language, {dateStyle: "medium", timeStyle: "medium"});
    }

    function changeSort(column) {
        setSort(current => ({
            column,
            direction: current.column === column && current.direction === "asc" ? "desc" : "asc"
        }));
    }

    function closeFilter() {
        setFilterAnchor(null);
    }

    function handleRowKeyDown(event, area) {
        // ignore key events of nested controls, e.g. the links menu
        if (event.key === "Enter" && event.target === event.currentTarget) {
            event.preventDefault();
            onRowClick(area);
        }
    }

    function renderFilter() {
        return (
            <Stack direction="row" spacing={1} sx={{alignItems: "center", mb: 1}}>
                <Button
                    startIcon={<FilterList />}
                    aria-haspopup="dialog"
                    onClick={event => setFilterAnchor(event.currentTarget)}
                >
                    {t("observationAreas.table.filter")}
                </Button>
                {filterActive && <Chip size="small" label={searchText.trim()} onDelete={() => setSearchText("")} />}
                <Popover
                    open={filterAnchor !== null}
                    anchorEl={filterAnchor}
                    onClose={closeFilter}
                    anchorOrigin={{vertical: "bottom", horizontal: "left"}}
                    slotProps={{paper: {role: "dialog", "aria-label": t("observationAreas.table.filter")}}}
                >
                    <Box
                        component="form"
                        sx={{p: 2, width: "22rem"}}
                        onSubmit={event => {
                            event.preventDefault();
                            closeFilter();
                        }}
                    >
                        <TextField
                            autoFocus
                            fullWidth
                            size="small"
                            type="search"
                            label={t("observationAreas.table.search")}
                            value={searchText}
                            onChange={event => setSearchText(event.target.value)}
                        />
                    </Box>
                </Popover>
            </Stack>
        );
    }

    function renderRow(area) {
        return (
            <TableRow
                key={area.id}
                hover
                tabIndex={0}
                onClick={() => onRowClick(area)}
                onKeyDown={event => handleRowKeyDown(event, area)}
                sx={{cursor: "pointer"}}
            >
                <TableCell>{area.name}</TableCell>
                <TableCell>{formatCoordinates(area) || "–"}</TableCell>
                <TableCell>
                    <Chip
                        size="small"
                        color={area.processingEnabled ? "secondary" : "default"}
                        label={getStatusText(area)}
                    />
                </TableCell>
                <TableCell>{area.saeStreamKey || "–"}</TableCell>
                <TableCell sx={{whiteSpace: "nowrap"}}>{getLastMessageText(area) || "–"}</TableCell>
                {/* clicks in the links menu must not open the details dialog */}
                <TableCell onClick={event => event.stopPropagation()} sx={{cursor: "default"}}>
                    <ObservationAreaLinksMenu links={area.links} />
                </TableCell>
            </TableRow>
        );
    }

    return (
        <Box sx={{mt: 2, mb: 12}}>
            {renderFilter()}
            <TableContainer component={Paper}>
                <Table size="small" aria-label={t("observationAreas.title")}>
                    <TableHead>
                        <TableRow>
                            {SORTABLE_COLUMNS.map(column => (
                                <TableCell
                                    key={column.id}
                                    sortDirection={sort.column === column.id ? sort.direction : false}
                                >
                                    <TableSortLabel
                                        active={sort.column === column.id}
                                        direction={sort.column === column.id ? sort.direction : "asc"}
                                        onClick={() => changeSort(column.id)}
                                    >
                                        {t(column.label)}
                                    </TableSortLabel>
                                </TableCell>
                            ))}
                            <TableCell>{t("observationArea.links")}</TableCell>
                        </TableRow>
                    </TableHead>
                    <TableBody>
                        {visibleAreas.map(renderRow)}
                        {visibleAreas.length === 0 && (
                            <TableRow>
                                <TableCell colSpan={SORTABLE_COLUMNS.length + 1} align="center">
                                    {t("observationAreas.table.noMatch")}
                                </TableCell>
                            </TableRow>
                        )}
                    </TableBody>
                </Table>
            </TableContainer>
        </Box>
    );
}

ObservationAreaTable.propTypes = {
    observationAreas: PropTypes.array.isRequired,
    onRowClick: PropTypes.func.isRequired
};

export default ObservationAreaTable;
