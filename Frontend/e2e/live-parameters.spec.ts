import { test, expect, type Page } from '@playwright/test';
import { newUserPage, startedRoomWithCursist } from './helpers';

// Sprintdoel sprint 2: de lector stuurt de patiëntparameters live aan en de cursist
// ziet ze op een volledige monitor. Deze flow test dat van begin tot einde:
// lector (REST PATCH /api/rooms/{code}/simulation/vitals) -> backend
// -> STOMP /topic/rooms/{code}/vitals -> monitor cursist.

test.describe('Live parameters lector -> cursist', () => {
  test.describe.configure({ mode: 'serial' });

  let lector: Page;
  let cursist: Page;

  test.beforeAll(async ({ browser, request, baseURL }) => {
    test.setTimeout(90_000);
    lector = await newUserPage(browser, baseURL);
    cursist = await newUserPage(browser, baseURL);
    await startedRoomWithCursist(lector, cursist, request, `E2E live ${Date.now()}`);
  });

  test.afterAll(async () => {
    await lector?.context().close();
    await cursist?.context().close();
  });

  test('waarden staan uit bij het joinen en verschijnen na een klik (HF)', async () => {
    const hfOff = cursist.getByRole('button', { name: 'Start ECG' });
    await expect(hfOff).toHaveAttribute('aria-pressed', 'false');
    await expect(hfOff).toHaveText('--');

    await hfOff.click();

    const hfOn = cursist.getByRole('button', { name: 'Stop ECG' });
    await expect(hfOn).toHaveAttribute('aria-pressed', 'true');
    await expect(hfOn).toHaveText(/^\d+$/);
  });

  test('lector verhoogt de hartfrequentie en de cursist ziet de nieuwe waarde', async () => {
    const lectorValue = lector.getByTestId('hf-value');
    await expect(lectorValue).toHaveText(/^\d+$/);
    const before = Number((await lectorValue.textContent())!.trim());

    // Blijf binnen het bereik 0–220 bpm.
    const delta = before >= 220 ? -1 : 1;
    const button = delta > 0 ? 'Hartfrequentie verhogen' : 'Hartfrequentie verlagen';
    const expected = before + delta;

    const patch = lector.waitForResponse(response =>
      response.url().endsWith('/vitals') && response.request().method() === 'PATCH');
    await lector.getByRole('button', { name: button }).click();
    expect((await patch).ok(), 'PATCH /vitals moet slagen').toBeTruthy();

    await expect(lectorValue).toHaveText(String(expected));
    await expect(cursist.getByRole('button', { name: 'Stop ECG' }))
      .toHaveText(String(expected), { timeout: 10_000 });
  });

  test('cursist zet IBP aan en weer uit', async () => {
    const ibpOff = cursist.getByRole('button', { name: 'Start IBP' });
    await expect(ibpOff).toHaveAttribute('aria-pressed', 'false');
    await expect(ibpOff).toHaveText('--');

    await ibpOff.click();
    const ibpOn = cursist.getByRole('button', { name: 'Stop IBP' });
    await expect(ibpOn).toHaveAttribute('aria-pressed', 'true');
    await expect(ibpOn).toHaveText(/^\d+\/\d+$/);

    await ibpOn.click();
    await expect(cursist.getByRole('button', { name: 'Start IBP' })).toHaveText('--');
  });
});
