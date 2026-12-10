// Recette opt-in exclusivement sur une installation locale et une entité jetable.
// Aucun appel distant ni mot de passe écrit dans les logs.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const { createHash } = require('node:crypto');

const local = value => {
  const u = new URL(value);
  assert.ok(['localhost', '127.0.0.1', '[::1]'].includes(u.hostname), 'URL de test locale obligatoire');
  assert.ok(['http:', 'https:'].includes(u.protocol));
  return u.href.replace(/\/$/, '');
};
const front = local(process.env.TCUCL_E2E_FRONT || 'http://localhost:8081');
const api = local(process.env.TCUCL_E2E_API || 'http://localhost:8080/api');
const email = process.env.TCUCL_E2E_EMAIL;
const mdp = process.env.TCUCL_E2E_PASSWORD;
const classeur = process.env.TCUCL_E2E_XLSX;
const nom = process.env.TCUCL_E2E_ENTITE;
assert.equal(process.env.TCUCL_E2E_ALLOW_WRITES, '1', 'Recette destructive opt-in sur entité jetable uniquement');
assert.ok(email && mdp && classeur && nom?.startsWith('Recette E2E'), 'Compte admin, fichier et entité préfixée Recette E2E nécessaires');
const source = fs.readFileSync(classeur);
const sha = b => createHash('sha256').update(b).digest('hex');

(async () => {
  const browser = await chromium.launch({headless: true, ...(process.env.CHROMIUM_PATH ? {executablePath:process.env.CHROMIUM_PATH} : {})});
  const context = await browser.newContext({acceptDownloads:true});
  const page = await context.newPage();
  page.setDefaultTimeout(30000);
  const jsErrors=[];
  page.on('pageerror', e=>jsErrors.push(e.message));
  await context.route('**/*', route => {
    const u=new URL(route.request().url());
    return ['http:', 'https:'].includes(u.protocol) && ![new URL(front).origin,new URL(api).origin].includes(u.origin)
      ? route.abort() : route.continue();
  });
  try {
    for (const chemin of ['dashboard','outil-de-suivi','trajectoire-carbone','pilotage-scenario']) {
      await page.goto(front+'/'+chemin);
      await page.waitForURL(/\/login(?:[?#].*)?$/);
    }
    console.log('OK : routes protégées sans connexion');
    await page.locator('#email').fill(email);
    await page.locator('#password').fill(mdp);
    await page.getByRole('button',{name:'Login',exact:true}).click();
    await page.waitForURL(/\/dashboard(?:[?#].*)?$/);
    const utilisateur=await page.evaluate(()=>JSON.parse(localStorage.getItem('user_info')));
    assert.equal(utilisateur.entiteNom,nom);
    assert.equal(utilisateur.estAdmin,true);
    assert.equal(utilisateur.superAdmin,false);
    const token=await page.evaluate(()=>localStorage.getItem('auth_token'));
    assert.ok(token);
    const headers={Authorization:'Bearer '+token};
    const url=api+'/historiques/'+utilisateur.entiteId;
    const request=async (suffix='',expected=200) => {
      const r=await context.request.get(url+suffix,{headers});
      assert.equal(r.status(),expected);return r;
    };
    assert.ok(!(await (await request()).json()).includes(2025),'L’archive 2025 existe déjà : arrêt sans écriture.');
    await page.reload();await page.waitForURL(/\/dashboard(?:[?#].*)?$/);
    const bloc=page.locator('app-import-historique');
    await bloc.getByRole('heading',{name:'Bilans historiques'}).waitFor();
    await bloc.locator('input[type=file]').setInputFiles(classeur);
    await bloc.getByRole('button',{name:'Prévisualiser'}).click();
    await bloc.getByRole('heading',{name:'Bilan 2025',exact:true}).waitFor();
    await bloc.getByRole('button',{name:/Rapport de lecture/}).click();
    const rapport=bloc.locator('dialog[open]');
    await rapport.getByRole('heading',{name:/Rapport de lecture/}).waitFor();
    // Les valeurs précédentes de l’entité de test doivent être restaurées ensuite.
    for (const c of await rapport.locator('input[type=checkbox]').all()) await c.check();
    await rapport.getByRole('button',{name:'Terminer la consultation'}).click();
    await bloc.getByRole('button',{name:/Confirmer l’import/}).click();
    const archive=bloc.locator('.archive-list li').filter({hasText:'Bilan 2025'});
    await archive.waitFor();
    assert.ok((await (await request()).json()).includes(2025));
    const exportSource=await request('/2025/source');
    assert.equal(sha(await exportSource.body()),sha(source));
    const [download]=await Promise.all([page.waitForEvent('download'),archive.getByRole('button',{name:'Télécharger le classeur'}).click()]);
    assert.equal(sha(fs.readFileSync(await download.path())),sha(source));
    console.log('OK : prévisualisation, confirmation, conservation et téléchargement du classeur');
    await archive.getByRole('button',{name:'Comparer / recalculer'}).click();
    await bloc.getByRole('button',{name:'Utiliser le recalcul'}).click();
    await bloc.locator('dialog[open]').waitFor({state:'detached'});
    assert.equal((await (await request('/2025/recalcul')).json()).source,'RECALCUL');
    await archive.getByRole('button',{name:'Supprimer',exact:true}).click();
    const suppression=bloc.locator('dialog[open]');
    await suppression.getByRole('radio',{name:/Annuler l’import et supprimer l’archive/}).check();
    await suppression.getByRole('button',{name:'Confirmer l’annulation de l’import'}).click();
    await archive.waitFor({state:'detached'});
    await request('/2025/source',404);
    assert.equal(jsErrors.length,0,'Erreur JavaScript non interceptée : '+jsErrors.join('; '));
    console.log('OK : recalcul, restauration et suppression. Recette navigateur réussie.');
  } finally {
    // En cas d’échec après une confirmation, conserver l’état pour diagnostic (entité jetable).
    await browser.close();
  }
})().catch(e=>{console.error('Échec recette :', e.message);process.exitCode=1;});
