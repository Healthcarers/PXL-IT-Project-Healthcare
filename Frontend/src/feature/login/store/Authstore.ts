import { ref } from "vue";
import { defineStore } from "pinia";
import axios from "axios";
import { API_BASE_URL } from "../../../config/api";
import type { PersonRegistration } from "../../registratie/type/PersonRegistration";
import type { PersonLogin } from "../type/PersonLogin";
import type { Person } from "../../registratie/type/Person";
import api from "../services/refreshService";
import router from "../../../router";

export const useAuthStore = defineStore("auth", () => {
  const loading = ref(false);
  const error = ref<string | null>(null);
  const person = ref<Person | null>(null);

  const emptyPersonRegistration = (): PersonRegistration => ({
    firstname: "",
    lastname: "",
    email: "",
    password: "",
    passwordRepeated: "",
  });

  let personRegistration = ref<PersonRegistration>(emptyPersonRegistration());

  function resetPersonRegistration() {
    personRegistration.value = emptyPersonRegistration();
  }

  async function registerPerson() {
    loading.value = true;
    error.value = null;

    try {
      const url = `${API_BASE_URL}/auth/register`;
      const res = await axios.post(url, personRegistration.value);
      resetPersonRegistration();

      return res.data;
    } catch (err: unknown) {
      if (axios.isAxiosError(err)) {
        const status = err.response?.status;
        const data = err.response?.data;

        if (status === 400) {
          error.value =
            data ??
            data?.errors[0] ??
            data?.error ??
            "De ingevoerde gegevens zijn ongeldig.";
        } else {
          error.value =
            data?.message ??
            "Er is een fout opgetreden tijdens de registratie.";
        }
      } else if (err instanceof Error) {
        error.value = err.message;
      } else {
        error.value = "Er is een onbekende fout opgetreden.";
      }
    } finally {
      loading.value = false;
    }
  }

  let personLogin = ref<PersonLogin>({
    email: "",
    password: "",
  });
  async function login() {
    loading.value = true;
    error.value = null;

    try {
      const url = `${API_BASE_URL}/auth/login`;
      const res = await axios.post(url, personLogin.value, {
        withCredentials: true,
      });

      const loggedInPerson: Person = res.data;
      person.value = loggedInPerson;

      if (loggedInPerson.role === "CURSIST") {
        await router.push("/");
      } else if (loggedInPerson.role === "LECTOR") {
        await router.push("/rooms/new");
      } else if (loggedInPerson.role === "ADMIN") {
        await router.push("/admin");
      }

      return res.data;
    } catch (err: unknown) {
      if (axios.isAxiosError(err)) {
        const status = err.response?.status;
        const data = err.response?.data;

        if (status === 400) {
          error.value =
            data ??
            data?.errors[0] ??
            data?.error ??
            "De ingevoerde gegevens zijn ongeldig.";
        } else {
          error.value =
            data?.message ?? "Er is een fout opgetreden tijdens de login.";
        }
      } else if (err instanceof Error) {
        error.value = err.message;
      } else {
        error.value = "Er is een onbekende fout opgetreden.";
      }
    } finally {
      loading.value = false;
    }
  }

  async function isAuthenticated(): Promise<Person> {
    loading.value = true;
    error.value = null;

    try {
      const res = await api.get("/auth/me");

      const authenticatedPerson: Person = res.data;

      person.value = authenticatedPerson;

      return authenticatedPerson;
    } catch (err) {
      person.value = null;
      throw new Error("Not authenticated");
    } finally {
      loading.value = false;
    }
  }
  async function logout() {
    loading.value = true;
    error.value = null;

    try {
      await api.post("/auth/logout");
      return;
    } catch (err: unknown) {
      let message = "Uitloggen is mislukt. Probeer opnieuw.";

      if (axios.isAxiosError(err)) {
        const responseMessage = err.response?.data?.message;
        if (typeof responseMessage === "string" && responseMessage.trim()) {
          message = responseMessage;
        }
      } else if (err instanceof Error && err.message.trim()) {
        message = err.message;
      }

      error.value = message;
      throw new Error(message);
    } finally {
      loading.value = false;
    }
  }

  return {
    personRegistration: personRegistration,
    loading,
    error,
    person,
    isAuthenticated,
    registerPerson,
    resetPersonRegistration,
    login,
    logout,
    personLogin: personLogin,
  };
});
