import { test, expect } from '@playwright/test';
import { login, registerCursist } from './helpers';

// Toegangscontrole in de router (meta.requiresAuth, meta.role, meta.guestOnly)
// en uitloggen met bevestiging. Gebruikt een nieuw geregistreerde cursist,
// dus geen vast testaccount nodig.

test.describe('Toegang en uitloggen', () => {
  test('niet ingelogd: beveiligde pagina\'s sturen door naar login', async ({ page }) => {
    for (const path of ['/', '/rooms/new', '/scenarios', '/monitor?code=ABC123']) {
      await page.goto(path);
      await expect(page, `${path} moet naar /login gaan`).toHaveURL(/\/login$/);
    }
  });

  test('cursist heeft geen toegang tot lectorpagina\'s en niet terug naar login', async ({ page, request }) => {
    await login(page, await registerCursist(request));
    await expect(page).toHaveURL('/');

    for (const path of ['/rooms/new', '/scenarios', '/admin']) {
      await page.goto(path);
      await expect(page, `${path} moet naar /unauthorized gaan`).toHaveURL(/\/unauthorized$/);
    }

    // Een ingelogde gebruiker mag niet terug naar login of registratie.
    await page.goto('/login');
    await expect(page).toHaveURL('/');
    await page.goto('/registration');
    await expect(page).toHaveURL('/');
  });

  test('cursist logt uit na bevestiging en is daarna echt uitgelogd', async ({ page, request }) => {
    await login(page, await registerCursist(request));
    await expect(page).toHaveURL('/');

    const navigation = page.getByRole('banner');

    // Annuleren houdt de sessie open.
    await navigation.getByRole('button', { name: 'Uitloggen' }).click();
    const confirm = page.getByRole('dialog', { name: 'Uitloggen?' });
    await expect(confirm).toContainText('Weet je zeker dat je wilt uitloggen?');
    await confirm.getByRole('button', { name: 'Annuleren' }).click();
    await expect(confirm).toBeHidden();
    await expect(page).toHaveURL('/');

    // Bevestigen logt uit.
    await navigation.getByRole('button', { name: 'Uitloggen' }).click();
    await confirm.getByRole('button', { name: 'Uitloggen' }).click();
    await expect(page).toHaveURL(/\/login$/);

    // De cookies zijn weg: de startpagina vraagt opnieuw om in te loggen.
    await page.goto('/');
    await expect(page).toHaveURL(/\/login$/);
  });
});
