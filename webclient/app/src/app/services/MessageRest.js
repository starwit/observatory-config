import axios from "axios";

// Separate instance without the global error interceptor: the status is polled, and a failing poll is
// reported as "no live data" instead of an error toast on every attempt.
const statusClient = axios.create();

class MessageRest {
    constructor() {
        this.baseUrl = window.location.pathname + "api/message";
    }

    getAvailableStreams = () => {
        return axios.get(this.baseUrl + "/streams");
    };

    getLiveDataStatus = () => {
        return statusClient.get(this.baseUrl + "/status");
    };
}

export default MessageRest;
