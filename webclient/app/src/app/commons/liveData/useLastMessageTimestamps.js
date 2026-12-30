import {useEffect, useMemo, useState} from "react";
import MessageRest from "../../services/MessageRest";

const POLL_INTERVAL_MS = 5000;

/**
 * Polls the time of the last message of all streams. The latest known values are kept if a request fails.
 *
 * @returns {Object<string, number>} epoch milliseconds by stream key
 */
function useLastMessageTimestamps() {
    const messageRest = useMemo(() => new MessageRest(), []);
    const [timestamps, setTimestamps] = useState({});

    useEffect(() => {
        let cancelled = false;

        function poll() {
            messageRest.getLastMessageTimestamps()
                .then(({data}) => {
                    if (!cancelled) setTimestamps(data ?? {});
                })
                .catch(() => {/* keep the latest known values */});
        }

        poll();
        const interval = setInterval(poll, POLL_INTERVAL_MS);
        return () => {
            cancelled = true;
            clearInterval(interval);
        };
    }, [messageRest]);

    return timestamps;
}

export default useLastMessageTimestamps;
