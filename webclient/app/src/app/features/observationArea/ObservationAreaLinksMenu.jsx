import ExpandMoreIcon from "@mui/icons-material/ExpandMore";
import {Button, Menu, MenuItem} from "@mui/material";
import PropTypes from "prop-types";
import {useState} from "react";
import {useTranslation} from "react-i18next";

function ObservationAreaLinksMenu(props) {
    const {links} = props;
    const {t} = useTranslation();
    const [anchor, setAnchor] = useState(null);

    if (!links || links.length === 0) {
        return "–";
    }

    const open = anchor !== null;
    const sortedLinks = [...links].sort((a, b) => (a.name ?? "").localeCompare(b.name ?? ""));

    return (
        <>
            <Button
                size="small"
                endIcon={<ExpandMoreIcon />}
                aria-haspopup="menu"
                aria-expanded={open}
                onClick={event => setAnchor(event.currentTarget)}
            >
                {t("observationArea.links")} ({links.length})
            </Button>
            <Menu anchorEl={anchor} open={open} onClose={() => setAnchor(null)}>
                {sortedLinks.map(link => (
                    <MenuItem
                        key={link.id}
                        component="a"
                        href={link.url}
                        target="_blank"
                        rel="noopener noreferrer"
                        onClick={() => setAnchor(null)}
                    >
                        {link.name}
                    </MenuItem>
                ))}
            </Menu>
        </>
    );
}

ObservationAreaLinksMenu.propTypes = {
    links: PropTypes.arrayOf(PropTypes.shape({
        id: PropTypes.number,
        name: PropTypes.string,
        url: PropTypes.string
    }))
};

export default ObservationAreaLinksMenu;
