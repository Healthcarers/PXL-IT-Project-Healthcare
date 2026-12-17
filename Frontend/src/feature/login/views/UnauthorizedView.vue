<template>
  <div class="min-h-screen flex items-center justify-center bg-gray-100 px-4">
    <div class="w-full max-w-md rounded-2xl bg-white p-8 text-center shadow-lg">
      <div class="mb-4 text-7xl font-bold text-red-500">403</div>

      <h1 class="mb-3 text-2xl font-bold text-gray-800">Geen toegang</h1>

      <p class="mb-8 text-gray-600 leading-relaxed">
        Je account heeft geen rechten om deze pagina te bekijken.
      </p>

      <button
        @click="goToStartPage"
        class="rounded-lg bg-blue-600 px-6 py-3 font-semibold text-white transition hover:bg-blue-700 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:ring-offset-2"
      >
        Terug naar mijn startpagina
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from "vue-router";
import { useAuthStore } from "../store/Authstore";

const router = useRouter();
const authStore = useAuthStore();

function goToStartPage() {
  const routeName =
    authStore.person?.role === "LECTOR"
      ? "create-room"
      : authStore.person?.role === "ADMIN"
        ? "admin"
        : "home";

  void router.replace({ name: routeName });
}
</script>
