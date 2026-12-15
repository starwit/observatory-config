import {useEffect, useMemo, useState} from "react";
import {useTranslation} from "react-i18next";
import {toast} from "react-toastify";
import MessageRest from "../../services/MessageRest";

const POLL_INTERVAL_MS = 5000;
const TOAST_ID = "live-data-unavailable";

/**
 * Polls the live data status while `active` is set and warns the user with a toast if no live data is available,
 * either because Valkey is disabled in the configuration, the connection to Valkey is down, or `streamKey` (if given)
 * delivers no data.
 *
 * @returns {{enabled: boolean, brokerConnected: boolean, availableStreams: string[]} | null} the latest status,
 *          null until known
 */
function useLiveDataStatus(active, streamKey) {
    const {t} = useTranslation();
    const messageRest = useMemo(() => new MessageRest(), []);
    const [status, setStatus] = useState(null);

    useEffect(() => {
        if (!active) {
            setStatus(null);
            return;
        }
        let cancelled = false;

        function poll() {
            messageRest.getLiveDataStatus()
                .then(response => response.data)
                // a failed request means the backend can't be asked, not that Valkey is disabled
                .catch(() => ({enabled: true, brokerConnected: false, availableStreams: []}))
                .then(newStatus => {
                    if (!cancelled) setStatus(prev => isSameStatus(prev, newStatus) ? prev : newStatus);
                });
        }

        poll();
        const interval = setInterval(poll, POLL_INTERVAL_MS);
        return () => {
            cancelled = true;
            clearInterval(interval);
        };
    }, [active]);

    const message = !active || status === null ? null
        : !status.enabled ? t("liveData.unavailable.disabled")
            : !status.brokerConnected ? t("liveData.unavailable.broker")
                : streamKey && !status.availableStreams.includes(streamKey) ? t("liveData.unavailable.stream", {stream: streamKey})
                    : null;

    useEffect(() => {
        if (message === null) {
            toast.dismiss(TOAST_ID);
        } else if (toast.isActive(TOAST_ID)) {
            toast.update(TOAST_ID, {render: message});
        } else {
            toast.warn(message, {toastId: TOAST_ID, autoClose: false});
        }
    }, [message]);

    useEffect(() => () => toast.dismiss(TOAST_ID), []);

    return status;
}

function isSameStatus(a, b) {
    return a !== null
        && a.enabled === b.enabled
        && a.brokerConnected === b.brokerConnected
        && [...a.availableStreams].sort().join() === [...b.availableStreams].sort().join();
}

export default useLiveDataStatus;
