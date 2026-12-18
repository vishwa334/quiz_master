import axios from "axios";
import { toast } from "react-toastify";
import { saveSession } from "../lib/session";

const register = async (user) => {
  try {
    const { data } = await axios.post("/api/register", user);
    if (data && data.userId) {
      console.log(
        "authService:register() Success: ",
        user.username,
        " successfully registerd."
      );
      toast.success("User registered successfully",{
        position: "top-center"
      });
      return { isRegistered: true, error: null };
    } else {
      console.error("authService:register() Error: ", data);
      toast.error("User registration failed",{
        position: "top-center"
      });
      return { isRegistered: false, error: data };

    }
  } catch (error) {
    // Show the server's reason (e.g. username taken, password too short) instead of a generic failure.
    const apiError = error.response && error.response.data && error.response.data.error;
    const fields = apiError && apiError.fields ? Object.entries(apiError.fields).map(([f, m]) => `${f} ${m}`).join(", ") : "";
    const message = apiError ? `${apiError.message}${fields ? ": " + fields : ""}` : "User registration failed";
    toast.error(message, { position: "top-center" });
    return { isRegistered: false, error: message };
  }
};

const login = async (username, password) => {
  try {
    const { data } = await axios.post("/api/login", {
      username: username,
      password: password,
    });

    if (data && data.jwtToken.length) {
      saveSession(data);
      console.log("authService:login() Success: ", data.user);
      return data;
    } else {
      console.error("authService:login() Error: ", data);
      return data;
    }
  } catch (error) {
    const status = error.response ? error.response.statusText || String(error.response.status) : "Network error";
    console.error("authService:login() Error: ", status);
    return status;
  }
};

const authServices = { register, login };
export default authServices;
