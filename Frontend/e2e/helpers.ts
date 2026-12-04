import { expect, test, type APIRequestContext, type Browser, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';

// Backend van de E2E-omgeving. In CI start auto-testing.yml de API op poort 8090.
export const API_URL = process.env.E2E_API_URL ?? 'http://localhost:8090/api';

export interface Account {
  email: string;
  password: string;
}

/**
 * Het lectoraccount komt uit de seed van de CI-job (auto-testing.yml registreert het
 * en zet de rol op LECTOR). Er staan bewust geen inloggegevens in de testcode:
 * geef ze mee via E2E_LECTOR_EMAIL en E2E_LECTOR_PASSWORD.
 */
export function lectorAccount(): Account {
  const email = process.env.E2E_LECTOR_EMAIL;
  const password = process.env.E2E_LECTOR_PASSWORD;
  test.skip(!email || !password, 'E2E_LECTOR_EMAIL en E2E_LECTOR_PASSWORD zijn niet ingesteld');
  return { email: email!, password: password! };
}

/**
 * Registreert een nieuwe cursist via de API met een wachtwoord dat pas tijdens de run
 * wordt aangemaakt. Zo heeft elke test een eigen, schone cursist en hangt hij niet af
 * van een vast testaccount.
 */
export async function registerCursist(request: APIRequestContext): Promise<Account> {
  const id = randomUUID().slice(0, 8);
  const account = { email: `e2e_${id}@test.com`, password: `E2e-${randomUUID()}` };
  const response = await request.post(`${API_URL}/auth/register`, {
    data: {
      firstname: 'E2E',
      lastname: `Cursist ${id}`,
      email: account.email,
      password: account.password,
      passwordRepeated: account.password,
    },
  });
  expect(response.ok(), `Registratie van de testcursist mislukt (HTTP ${response.status()})`).toBeTruthy();
  return account;
}

export async function login(page: Page, account: Account): Promise<void> {
  await page.goto('/login');
  await page.locator('#email').fill(account.email);
  await page.locator('#password').fill(account.password);
  await page.getByRole('button', { name: 'Login' }).click();
  await expect(page).not.toHaveURL(/\/login$/, { timeout: 15_000 });
}

/** Opent een tweede, volledig gescheiden browsercontext (eigen cookies) voor een tweede rol. */
export async function newUserPage(browser: Browser, baseURL: string | undefined): Promise<Page> {
  const context = await browser.newContext({ baseURL });
  return context.newPage();
}

/**
 * Lector logt in, sluit een eventueel nog actieve room (één lectoraccount voor alle
 * tests) en maakt een nieuwe room aan. Geeft de roomcode terug.
 */
export async function createRoomAsLector(page: Page, roomName: string): Promise<string> {
  await login(page, lectorAccount());

  const nameField = page.getByLabel('Naam van de room');
  const closeRoom = page.getByRole('button', { name: 'Room sluiten', exact: true });
  await expect(nameField.or(closeRoom)).toBeVisible({ timeout: 15_000 });

  if (await closeRoom.isVisible()) {
    const onLectorDashboard = /\/dashboard$/.test(new URL(page.url()).pathname);
    if (onLectorDashboard) {
      await closeRoom.click();
      await page.getByRole('dialog', { name: 'Room sluiten?' })
        .getByRole('button', { name: 'Room sluiten' }).click();
    } else {
      // Het hostdashboard vraagt de bevestiging met window.confirm.
      page.once('dialog', dialog => dialog.accept());
      await closeRoom.click();
    }
    // Na het sluiten gaat de app na 5 seconden terug naar Room aanmaken.
    await expect(page).toHaveURL(/\/rooms\/new$/, { timeout: 15_000 });
  }

  await nameField.fill(roomName);
  await page.getByLabel('Opdracht voor de cursisten').fill('Automatische E2E-test');
  await page.getByRole('button', { name: 'Room aanmaken' }).click();

  await expect(page).toHaveURL(/\/host\/rooms\/[^/]+$/);
  await expect(page.getByRole('heading', { name: roomName })).toBeVisible();
  const roomCode = new URL(page.url()).pathname.split('/').pop()!.toUpperCase();
  const scenarioSelect = page.getByLabel('Scenario', { exact: true });
  const firstScenario = scenarioSelect.locator('option').nth(1);
  await expect(firstScenario).toBeAttached({ timeout: 15_000 });
  const scenarioId = await firstScenario.getAttribute('value');
  if (!scenarioId) throw new Error('Er is geen gepubliceerd scenario beschikbaar voor de E2E-test.');
  const scenarioSaved = page.waitForResponse(response =>
    response.url().endsWith(`/rooms/${roomCode}/scenario`) && response.request().method() === 'PUT');
  await scenarioSelect.selectOption(scenarioId);
  expect((await scenarioSaved).ok(), 'Het E2E-scenario moet aan de room gekoppeld zijn').toBeTruthy();
  return roomCode;
}

/** Cursist opent de room met de roomcode en neemt deel. */
export async function joinRoomAsCursist(page: Page, roomCode: string): Promise<void> {
  await page.getByLabel('Deelnemen met een roomcode').fill(roomCode);
  await page.getByRole('button', { name: 'Room openen' }).click();
  await expect(page).toHaveURL(`/rooms/${roomCode}`);
  await page.getByRole('button', { name: 'Deelnemen aan room' }).click();
  await expect(page.getByText('Je neemt deel aan deze room.')).toBeVisible();
}

/** Lector start de room en de scenario-simulatie; de cursist komt op de monitor. */
export async function startSimulation(page: Page, roomCode: string): Promise<void> {
  await expect(page.getByRole('status', { name: 'Roomstatus' }))
    .toContainText('1 cursist in de room', { timeout: 20_000 });
  await page.getByRole('button', { name: 'Simulatie starten' }).click();
  await page.getByRole('dialog', { name: 'Simulatie starten?' })
    .getByRole('button', { name: 'Simulatie starten' }).click();
  await expect(page).toHaveURL(`/host/rooms/${roomCode}/dashboard`);
  await expect(page.getByRole('region', { name: 'Parameters (realtime)' })).toBeVisible();
  const scenario = page.getByRole('region', { name: 'Scenario' });
  await expect(scenario.getByText('Klaar om te starten')).toBeVisible();
  await scenario.getByRole('button', { name: 'Start', exact: true }).click();
  await expect(scenario.getByText('Actief')).toBeVisible();
}

/**
 * Volledige opstelling voor de monitorflows: lector maakt een room, een nieuwe cursist
 * neemt deel, de lector start en de cursist belandt automatisch op de monitor.
 */
export async function startedRoomWithCursist(
  lector: Page,
  cursist: Page,
  request: APIRequestContext,
  roomName: string,
): Promise<string> {
  const roomCode = await createRoomAsLector(lector, roomName);

  await login(cursist, await registerCursist(request));
  await expect(cursist).toHaveURL('/');
  await joinRoomAsCursist(cursist, roomCode);

  await startSimulation(lector, roomCode);

  // RoomView controleert de status elke 2 seconden en stuurt de cursist door.
  await expect(cursist).toHaveURL(`/monitor?code=${roomCode}`, { timeout: 15_000 });
  await expect(cursist.getByText('Live verbonden')).toBeVisible({ timeout: 15_000 });
  return roomCode;
}
