import {AppBar, Box, Container, Typography, Stack, Toolbar, Button, Tooltip, FormControl} from "@mui/material";
import React, {useEffect, useMemo, useState} from "react";
import {Grid} from '@mui/material';
import {useTranslation} from "react-i18next";
import AddFabButton from "../../commons/addFabButton/AddFabButton";
import ConfirmationDialog from "../../commons/dialog/ConfirmationDialog";
import LoadingSpinner from "../../commons/loadingSpinner/LoadingSpinner";
import ObservationAreaRest from "../../services/ObservationAreaRest";
import ObservationAreaDialog, {MODE as ObservationAreaDialogMode} from "./ObservationAreaDialog";
import ObservationAreaCard from "./ObservationAreaCard";
import ObservationAreaMap from "./ObservationAreaMap";
import ObservationAreaTable from "./ObservationAreaTable";
import {ViewList, Map, FileDownload, FileUpload, TableRows} from "@mui/icons-material";
import MapSidebar from "./MapSidebar";
import ObservationAreaExportDialog from "./ObservationAreaExportDialog";
import ObservationAreaImportDialog from "./ObservationAreaImportDialog";

const VIEW = Object.freeze({
    CARDS: "cards",
    MAP: "map",
    TABLE: "table"
});

function ObservationAreaOverview() {
    const [view, setView] = useState(VIEW.CARDS);
    // the view that was active before the table has been opened
    const [previousView, setPreviousView] = useState(VIEW.CARDS);
    const [isLiveTracking, setIsLiveTracking] = useState(false);

    const {t} = useTranslation();
    const observationAreaRest = useMemo(() => new ObservationAreaRest(), []);
    const [observationAreas, setObservationAreas] = useState(null);
    const [selectedArea, setSelectedArea] = useState(null);

    const [openUpdateDialog, setOpenUpdateDialog] = useState(false);
    const [updateDialogMode, setUpdateDialogMode] = useState(ObservationAreaDialogMode.CREATE);
    const [openDeleteDialog, setOpenDeleteDialog] = useState(false);
    const [openExportDialog, setOpenExportDialog] = useState(false);
    const [openImportDialog, setOpenImportDialog] = useState(false);
    const [viewState, setViewState] = useState({
        longitude: 0,
        latitude: 36.7,
        zoom: 2.1,
        maxZoom: 20,
        pitch: 0,
        bearing: 0
    });

    function changeView(newView) {
        if (newView !== VIEW.TABLE) {
            setPreviousView(newView);
        }
        setView(newView);
        setSelectedArea(null);
    }

    function openDialogWithMode(mode) {
        setUpdateDialogMode(mode);
        setOpenUpdateDialog(true);
    }

    function createArea() {
        setSelectedArea(null);
        openDialogWithMode(ObservationAreaDialogMode.CREATE);
    }

    function editArea(area) {
        setSelectedArea(area);
        openDialogWithMode(ObservationAreaDialogMode.UPDATE);
    }

    function copyArea(area) {
        setSelectedArea(area);
        openDialogWithMode(ObservationAreaDialogMode.COPY);
    }

    function promptDeleteArea(area) {
        setSelectedArea(area);
        setOpenDeleteDialog(true);
    }

    function deleteArea(area) {
        setOpenDeleteDialog(false);
        observationAreaRest.delete(area.id)
            .then(response => {
                reloadObservationAreas();
            });
    }

    useEffect(() => {
        reloadObservationAreas();
    }, []);

    function reloadObservationAreas() {
        observationAreaRest.findAll().then(response => {
            setObservationAreas(response.data);
            setViewState({
                longitude: response.data[0]?.centerlongitude ?? 10.786965,
                latitude: response.data[0]?.centerlatitude ?? 52.424249,
                zoom: 13,
                pitch: 0,
                bearing: 0
            });
        });
    }

    function onSelect(area) {
        setSelectedArea(area.object);
    }

    function renderMap() {
        if (view === VIEW.MAP) {
            return (
                <ObservationAreaMap
                    data={observationAreas}
                    viewState={viewState}
                    onLoad={reloadObservationAreas}
                    onSelect={onSelect}
                    showLive={isLiveTracking}
                    onToggleLive={toggleLive} />
            );
        }
        return null;
    }

    function renderObservationAreas() {
        if (view !== VIEW.MAP) {
            if (!observationAreas) {
                return <LoadingSpinner message={t("observationAreas.loading")} />;
            }

            if (observationAreas.length === 0) {
                return <Typography variant="body1">{t("observationAreas.empty")}</Typography>;
            }

            if (view === VIEW.TABLE) {
                return <ObservationAreaTable observationAreas={observationAreas} onRowClick={editArea} />;
            }

            return (
                <Grid container spacing={5} sx={{marginTop: 0}}>
                    {observationAreas?.map(area => (
                        <Grid size={{sm: 6, xs: 12}} key={area.id}>
                            <ObservationAreaCard
                                onEditClick={() => editArea(area)}
                                onDeleteClick={() => promptDeleteArea(area)}
                                onCopyClick={() => copyArea(area)}
                                observationArea={area} />
                        </Grid>
                    ))}
                </Grid>
            );
        }
        return null;
    }

    function renderToolbarButton({label, icon, onClick, ...buttonProps}) {
        return (
            <Tooltip title={t(label)}>
                <Button
                    sx={{height: "2rem", minWidth: "3rem"}}
                    onClick={onClick}
                    aria-label={t(label)}
                    variant="text"
                    color="primary"
                    {...buttonProps}>
                    {icon}
                </Button>
            </Tooltip>
        );
    }

    function renderMapSwitch() {
        // stays unchanged while the table is open
        if (previousView === VIEW.MAP) {
            return renderToolbarButton({
                label: "button.viewlist",
                icon: <ViewList />,
                onClick: () => changeView(VIEW.CARDS)
            });
        }
        return renderToolbarButton({
            label: "button.map",
            icon: <Map />,
            onClick: () => changeView(VIEW.MAP)
        });
    }

    function renderTableSwitch() {
        const active = view === VIEW.TABLE;
        return renderToolbarButton({
            label: "button.table",
            icon: <TableRows />,
            onClick: () => changeView(active ? previousView : VIEW.TABLE),
            color: active ? "secondary" : "primary",
            "aria-pressed": active
        });
    }

    function renderSidebar() {
        if (view === VIEW.MAP && selectedArea != null) {
            return (<MapSidebar
                selected={selectedArea}
                observationAreas={observationAreas}
                onSelect={onSelect}
                editArea={editArea}
                copyArea={copyArea}
                deleteArea={promptDeleteArea}
                showLive={isLiveTracking}>
            </MapSidebar>);
        }
        return null;
    }

    function toggleLive() {
        setIsLiveTracking(!isLiveTracking);
    }

    function renderAppBar() {
        return (
            <AppBar
                color="inherit"
                position="sticky"
                sx={{top: 0, zIndex: theme => theme.zIndex.drawer + 2}}
            >
                <Stack direction="row"
                    sx={{
                        marginTop: "0.4rem",
                        height: "2.4rem",
                        width: "100%",
                        px: 1
                    }}
                    useFlexGap>
                    <Box sx={{flex: 1, display: "flex", justifyContent: "flex-start"}}>
                        <FormControl sx={{flexDirection: "row"}}>
                            {renderMapSwitch()}
                            {renderTableSwitch()}
                        </FormControl>
                    </Box>
                    <Box sx={{flex: 1, display: "flex", justifyContent: "center"}}>
                        <Typography variant={"h2"} sx={{color: "text.primary", textAlign: "center", paddingTop: 0}}>
                            Observatory
                        </Typography>
                    </Box>
                    <Box sx={{flex: 1, display: "flex", justifyContent: "flex-end"}}>
                        {renderToolbarButton({
                            label: "button.import",
                            icon: <FileUpload />,
                            onClick: () => setOpenImportDialog(true)
                        })}
                        {renderToolbarButton({
                            label: "button.export",
                            icon: <FileDownload />,
                            onClick: () => setOpenExportDialog(true)
                        })}
                    </Box>
                </Stack>
            </AppBar>
        );
    }

    return (
        <>
            {renderSidebar()}
            {renderAppBar()}
            <Container>
                <Toolbar />
                {renderMap()}
                {renderObservationAreas()}
                <ConfirmationDialog
                    title={t("observationArea.delete.title")}
                    message={t("observationArea.delete.message")}
                    open={openDeleteDialog}
                    onClose={() => setOpenDeleteDialog(false)}
                    onSubmit={() => deleteArea(selectedArea)}
                    confirmTitle={t("button.delete")}
                />
                <ObservationAreaDialog
                    open={openUpdateDialog}
                    onSubmit={() => setOpenUpdateDialog(false)}
                    mode={updateDialogMode}
                    selectedArea={selectedArea}
                    update={reloadObservationAreas}
                />
                <ObservationAreaExportDialog
                    open={openExportDialog}
                    onClose={() => setOpenExportDialog(false)}
                    observationAreas={observationAreas}
                />
                <ObservationAreaImportDialog
                    open={openImportDialog}
                    onClose={() => setOpenImportDialog(false)}
                    onImported={reloadObservationAreas}
                />
                <AddFabButton onClick={createArea} />
            </Container>
        </>
    );
}

export default ObservationAreaOverview;
