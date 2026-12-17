import { mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import UnauthorizedView from "./UnauthorizedView.vue";

const { replaceMock, authStore } = vi.hoisted(() => ({
  replaceMock: vi.fn(),
  authStore: {
    person: null as { role: string } | null,
  },
}));

vi.mock("vue-router", () => ({
  useRouter: () => ({ replace: replaceMock }),
}));

vi.mock("../store/Authstore", () => ({
  useAuthStore: () => authStore,
}));

describe("UnauthorizedView.vue", () => {
  beforeEach(() => {
    replaceMock.mockReset();
    authStore.person = { role: "CURSIST" };
  });

  it("shows a forbidden message and returns a cursist to the start page", async () => {
    const wrapper = mount(UnauthorizedView);

    expect(wrapper.get(".text-7xl").text()).toBe("403");
    expect(wrapper.get("h1").text()).toBe("Geen toegang");
    expect(wrapper.text()).not.toContain("Log opnieuw in");

    await wrapper.get("button").trigger("click");

    expect(replaceMock).toHaveBeenCalledWith({ name: "home" });
  });
});
