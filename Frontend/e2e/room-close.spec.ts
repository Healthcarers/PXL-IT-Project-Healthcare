import { test, expect } from '@playwright/test';
import { newUserPage, startedRoomWithCursist } from './helpers';

// Lector sluit een lopende simulatie. De cursist op de monitor krijgt de melding
// dat de room gesloten is en gaat na 5 seconden terug naar Room joinen;
// de lector gaat na 5 seconden terug naar Room aanmaken.

test('lector sluit een gestarte room en de cursist wordt teruggestuurd naar Room joinen', async ({ browser, request, baseURL }) => {
  test.setTimeout(120_000);
  const lector = await newUserPage(browser, baseURL);
  const cursist = await newUserPage(browser, baseURL);

  try {
    await startedRoomWithCursist(lector, cursist, request, `E2E sluiten ${Date.now()}`);

    // Annuleren laat de room open.
    await lector.getByRole('button', { name: 'Room sluiten', exact: true }).click();
    const confirm = lector.getByRole('dialog', { name: 'Room sluiten?' });
    await confirm.getByRole('button', { name: 'Annuleren' }).click();
    await expect(confirm).toBeHidden();
    await expect(cursist).toHaveURL(/\/monitor\?code=/);

    // Bevestigen sluit de room.
    await lector.getByRole('button', { name: 'Room sluiten', exact: true }).click();
    await confirm.getByRole('button', { name: 'Room sluiten' }).click();
    await expect(lector.getByText('Deze room is gesloten. Je gaat over 5 seconden terug naar Room aanmaken.'))
      .toBeVisible();

    // De monitor van de cursist controleert de status elke 2 seconden.
    const closed = cursist.getByRole('dialog', { name: 'De room waar je in zat is gesloten' });
    await expect(closed).toBeVisible({ timeout: 10_000 });
    await expect(closed).toContainText('Over 5 seconden kun je een nieuwe roomcode ingeven.');

    // Zonder klik stuurt de dialoog de cursist na 5 seconden zelf door.
    await expect(cursist).toHaveURL('/', { timeout: 10_000 });
    await expect(cursist.getByLabel('Deelnemen met een roomcode')).toBeVisible();

    await expect(lector).toHaveURL(/\/rooms\/new$/, { timeout: 10_000 });
  } finally {
    await lector.context().close();
    await cursist.context().close();
  }
});
