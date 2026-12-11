import { createRouter, createWebHistory } from "vue-router";
import { useAuthStore } from "../feature/login/store/Authstore.ts";
import HomeView from "../feature/room/views/HomeView.vue";
import CreateRoomView from "../feature/room/views/CreateRoomView.vue";
import RoomView from "../feature/room/views/RoomView.vue";
import HostDashboardView from "../feature/room/views/HostDashboardView.vue";
import RegistrationView from "../feature/registratie/views/RegistrationView.vue";
import LoginView from "../feature/login/views/LoginView.vue";
import UnauthorizedView from "../feature/login/views/UnauthorizedView.vue";
import AdminDashboardView from "../feature/admin/views/AdminDashboardView.vue";
import RoomMonitorView from "../feature/room/views/RoomMonitorView.vue";

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),

  routes: [
    {
      path: "/",
      name: "home",
      component: HomeView,
      meta: { requiresAuth: true, role: "CURSIST" },
    },
    {
      path: "/registration",
      name: "registration",
      component: RegistrationView,
      meta: { guestOnly: true },
    },
    {
      path: "/login",
      name: "login",
      component: LoginView,
      meta: { guestOnly: true },
    },
    {
      path: "/rooms/new",
      name: "create-room",
      component: CreateRoomView,
      meta: { requiresAuth: true, role: "LECTOR" },
    },
    {
      path: "/scenarios",
      meta: { requiresAuth: true, role: "LECTOR" },
      children: [
        {
          path: "",
          name: "scenarios",
          component: () => import("../feature/scenario/views/ScenarioOverviewView.vue"),
        },
        {
          path: "new",
          name: "scenario-new",
          component: () => import("../feature/scenario/views/ScenarioView.vue"),
        },
        {
          path: ":scenarioId",
          name: "scenario-detail",
          component: () => import("../feature/scenario/views/ScenarioView.vue"),
          props: true,
        },
      ],
    },
    {
      path: "/rooms/:code",
      name: "room",
      component: RoomView,
      props: true,
      meta: { requiresAuth: true, role: "CURSIST" },
    },
    {
      path: "/monitor",
      name: "monitor",
      component: RoomMonitorView,
      props: (route) => ({
        code: typeof route.query.code === "string" ? route.query.code : "",
      }),
      meta: { requiresAuth: true, role: "CURSIST" },
    },
    {
      path: "/dashboard",
      name: "dashboard",
      redirect: { name: "create-room" },
      meta: { requiresAuth: true, role: "LECTOR" },
    },
    {
      path: "/host/rooms/:code",
      name: "host-dashboard",
      component: HostDashboardView,
      props: true,
      meta: { requiresAuth: true, role: "LECTOR" },
    },
    {
      path: "/host/rooms/:code/dashboard",
      name: "lector-dashboard",
      component: () => import("../feature/lector/views/LectorDashboardView.vue"),
      props: true,
      meta: { requiresAuth: true, role: "LECTOR" },
    },
    {
      path: '/host/rooms/:code/feedback',
      name: 'lector-feedback',
      component: () => import('../feature/lector/views/FeedbackView.vue'),
      props: true,
      meta: { requiresAuth: true, role: 'LECTOR' },
    },
    {
      path: "/admin",
      name: "admin",
      component: AdminDashboardView,
      meta: { requiresAuth: true, role: "ADMIN" },
    },
    {
      path: "/unauthorized",
      name: "unauthorized",
      component: UnauthorizedView,
      meta: { requiresAuth: false },
    },
  ],
});

router.beforeEach(async (to) => {
  const store = useAuthStore();

  let person;

  try {
    person = await store.isAuthenticated();
  } catch {
    if (to.meta.requiresAuth) {
      return { name: "login" };
    }

    return true;
  }

  // Ingelogde gebruikers mogen niet terug naar login of registratie.
  if (to.meta.guestOnly) {
    return person.role === "LECTOR"
      ? { name: "create-room" }
      : { name: "home" };
  }

  // Startpagina: cursist krijgt Join Room, lector krijgt Create Room.
  if (to.name === "home") {
    return person.role === "LECTOR" ? { name: "create-room" } : true;
  }

  // Controleer de vereiste gebruikersrol.
  if (to.meta.role && to.meta.role !== person.role) {
    return { name: "unauthorized" };
  }

  return true;
});

export default router;
