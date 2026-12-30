import React, {useEffect, useMemo, useRef, useState} from "react";
import {Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Typography} from "@mui/material";
import {UploadFile} from "@mui/icons-material";
import {useTranslation} from "react-i18next";
import {toast} from "react-toastify";
import PropTypes from "prop-types";
import ObservationAreaRest from "../../services/ObservationAreaRest";
import SelectableList from "./SelectableList";

function parseConfig(text) {
    const config = JSON.parse(text);
    const areas = config?.observationAreas;
    if (!Array.isArray(areas) || areas.length === 0 || areas.some(area => typeof area?.name !== "string")) {
        throw new Error("Not an observatory configuration export");
    }
    return config;
}

function ObservationAreaImportDialog(props) {
    const {open, onClose, onImported} = props;
    const {t} = useTranslation();
    const observationAreaRest = useMemo(() => new ObservationAreaRest(), []);
    const fileInput = useRef(null);
    const [fileName, setFileName] = useState(null);
    const [config, setConfig] = useState(null);
    // positions in the file, because ids are not relevant for the import
    const [selectedIndexes, setSelectedIndexes] = useState([]);
    const [invalidFile, setInvalidFile] = useState(false);
    const [importing, setImporting] = useState(false);

    function reset() {
        setFileName(null);
        setConfig(null);
        setSelectedIndexes([]);
        setInvalidFile(false);
    }

    useEffect(() => {
        if (open) {
            reset();
        }
    }, [open]);

    async function onFileChosen(event) {
        const file = event.target.files[0];
        // allows choosing the same file again
        event.target.value = "";
        if (!file) {
            return;
        }
        reset();
        setFileName(file.name);
        try {
            const parsedConfig = parseConfig(await file.text());
            setConfig(parsedConfig);
            setSelectedIndexes(parsedConfig.observationAreas.map((area, index) => index));
        } catch (error) {
            console.error("Cannot read import file", error);
            setInvalidFile(true);
        }
    }

    function importSelected() {
        setImporting(true);
        observationAreaRest.importAreas({
            ...config,
            observationAreas: config.observationAreas.filter((area, index) => selectedIndexes.includes(index))
        })
            .then(response => {
                toast.success(t("observationAreas.import.success", {count: response.data.length}));
                onImported();
                onClose();
            })
            .catch(() => {
                // already reported by ErrorHandler; the dialog stays open to change the selection
            })
            .finally(() => setImporting(false));
    }

    return (
        <Dialog sx={{zIndex: 10000}} open={open} onClose={importing ? undefined : onClose} fullWidth maxWidth="sm">
            <DialogTitle>{t("observationAreas.import.title")}</DialogTitle>
            <DialogContent dividers>
                <Stack spacing={2}>
                    <Stack direction="row" spacing={2} sx={{alignItems: "center"}}>
                        <Button
                            onClick={() => fileInput.current.click()}
                            disabled={importing}
                            startIcon={<UploadFile />}
                            variant="outlined"
                            sx={{flexShrink: 0}}>
                            {t("observationAreas.import.chooseFile")}
                        </Button>
                        <input
                            ref={fileInput}
                            type="file"
                            accept=".json,application/json"
                            onChange={onFileChosen}
                            hidden />
                        <Typography variant="body2" noWrap>{fileName}</Typography>
                    </Stack>
                    {invalidFile && <Alert severity="error">{t("observationAreas.import.invalidFile")}</Alert>}
                    {config && <Alert severity="info">{t("observationAreas.import.hint")}</Alert>}
                    {config &&
                        <SelectableList
                            items={config.observationAreas.map((area, index) => ({
                                key: index,
                                primary: area.name,
                                secondary: area.saeStreamKey
                            }))}
                            selectedKeys={selectedIndexes}
                            onChange={setSelectedIndexes} />
                    }
                </Stack>
            </DialogContent>
            <DialogActions>
                <Button onClick={onClose} disabled={importing}>{t("button.cancel")}</Button>
                <Button
                    onClick={importSelected}
                    disabled={selectedIndexes.length === 0 || importing}
                    variant="contained">
                    {t("observationAreas.import.submit", {count: selectedIndexes.length})}
                </Button>
            </DialogActions>
        </Dialog>
    );
}

ObservationAreaImportDialog.propTypes = {
    open: PropTypes.bool.isRequired,
    onClose: PropTypes.func.isRequired,
    onImported: PropTypes.func.isRequired
};

export default ObservationAreaImportDialog;
