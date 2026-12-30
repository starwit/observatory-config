import React from "react";
import {Checkbox, Divider, List, ListItem, ListItemButton, ListItemIcon, ListItemText} from "@mui/material";
import {useTranslation} from "react-i18next";
import PropTypes from "prop-types";

/**
 * Checkbox list with a "select all" entry.
 */
function SelectableList(props) {
    const {items, selectedKeys, onChange} = props;
    const {t} = useTranslation();

    const allSelected = items.length > 0 && selectedKeys.length === items.length;
    const someSelected = selectedKeys.length > 0 && !allSelected;

    function toggleItem(key) {
        onChange(selectedKeys.includes(key) ?
            selectedKeys.filter(selectedKey => selectedKey !== key) :
            [...selectedKeys, key]);
    }

    function toggleAll() {
        onChange(allSelected ? [] : items.map(item => item.key));
    }

    function renderEntry({onClick, primary, secondary, ...checkboxProps}) {
        return (
            <ListItemButton onClick={onClick}>
                <ListItemIcon>
                    <Checkbox edge="start" tabIndex={-1} disableRipple {...checkboxProps} />
                </ListItemIcon>
                <ListItemText primary={primary} secondary={secondary} />
            </ListItemButton>
        );
    }

    return (
        <List dense disablePadding>
            <ListItem disablePadding>
                {renderEntry({
                    onClick: toggleAll,
                    primary: t("observationAreas.export.selectAll"),
                    checked: allSelected,
                    indeterminate: someSelected
                })}
            </ListItem>
            <Divider />
            {items.map(item => (
                <ListItem key={item.key} disablePadding>
                    {renderEntry({
                        onClick: () => toggleItem(item.key),
                        primary: item.primary,
                        secondary: item.secondary,
                        checked: selectedKeys.includes(item.key)
                    })}
                </ListItem>
            ))}
        </List>
    );
}

SelectableList.propTypes = {
    items: PropTypes.arrayOf(PropTypes.shape({
        key: PropTypes.number.isRequired,
        primary: PropTypes.string,
        secondary: PropTypes.string
    })).isRequired,
    selectedKeys: PropTypes.arrayOf(PropTypes.number).isRequired,
    onChange: PropTypes.func.isRequired
};

export default SelectableList;
