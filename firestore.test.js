const { test, before, after } = require('node:test');
const { readFileSync } = require('node:fs');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} = require('@firebase/rules-unit-testing');

const PROJECT_ID = 'gen-lang-client-0865257731';

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: '127.0.0.1',
      port: 8085,
      rules: readFileSync('firestore.rules', 'utf8')
    }
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

test('Guest mode can read public catalog and config but cannot read private user data or write catalog', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertSucceeds(unauthDb.collection('movies').get());
  await assertSucceeds(unauthDb.collection('web_series').get());
  await assertSucceeds(unauthDb.collection('live_tv').get());
  await assertSucceeds(unauthDb.collection('actresses').get());
  await assertSucceeds(unauthDb.collection('notifications').get());
  await assertSucceeds(unauthDb.doc('admin_config/ads').get());
  await assertSucceeds(unauthDb.doc('admin_config/app_update').get());
  await assertSucceeds(unauthDb.doc('admin_config/support').get());

  await assertFails(unauthDb.doc('users/alice').get());
  await assertFails(unauthDb.doc('users/alice/my_list/t1').set({ titleId: 't1', title: 'Test' }));
  await assertFails(unauthDb.doc('movies/m1').set({ title: 'Unauthorized' }));
  await assertFails(unauthDb.doc('admin_config/app_update').set({ latest_version: '9.9.9' }));
  await assertFails(unauthDb.doc('admin_config/support').set({ whatsapp_number: '123456' }));
});

test('Only verified admin can write admin_config, movies, web_series, live_tv, actresses, and notifications', async () => {
  const adminDb = testEnv.authenticatedContext('admin_uid', {
    email: 'chanelentertainment93@gmail.com',
    email_verified: true
  }).firestore();

  const regularDb = testEnv.authenticatedContext('alice_uid', {
    email: 'alice@example.com',
    email_verified: true
  }).firestore();

  await assertSucceeds(
    adminDb.doc('admin_config/ads').set({
      unityGameId: '14851',
      rewardedPlacementId: 'Rewarded_Android',
      interstitialPlacementId: 'Interstitial_Android',
      enableRealAds: false
    })
  );
  await assertSucceeds(
    adminDb.doc('admin_config/app_update').set({
      latest_version: '1.2.0',
      release_notes: 'Ultra Boost HDR & Live Alerts'
    })
  );
  await assertSucceeds(
    adminDb.doc('movies/m_1').set({
      title: 'Admin Movie',
      streamUrl: 'https://example.com/movie.m3u8',
      is_featured: true
    })
  );
  await assertSucceeds(
    adminDb.doc('admin_config/support').set({
      whatsapp_number: '9779800000000',
      whatsapp_message: 'Hello SanFlix-Pro Support'
    })
  );
  await assertSucceeds(
    adminDb.doc('notifications/n_1').set({
      title: 'New Movie Added',
      message: 'Admin Movie is now streaming!',
      category: 'NEW_MOVIE'
    })
  );

  await assertFails(regularDb.doc('admin_config/ads').set({ enableRealAds: true }));
  await assertFails(regularDb.doc('admin_config/app_update').set({ latest_version: '2.0.0' }));
  await assertFails(regularDb.doc('admin_config/support').set({ whatsapp_number: '000000' }));
  await assertFails(regularDb.doc('movies/m_2').set({ title: 'Hack' }));
  await assertFails(regularDb.doc('notifications/n_2').set({ title: 'Spam' }));
});

test('Owner-isolated user profile, my_list, and watch_history enforce strict uid boundaries', async () => {
  const aliceDb = testEnv.authenticatedContext('alice_uid', {
    email: 'alice@example.com',
    email_verified: true
  }).firestore();

  const bobDb = testEnv.authenticatedContext('bob_uid', {
    email: 'bob@example.com',
    email_verified: true
  }).firestore();

  await assertSucceeds(
    aliceDb.doc('users/alice_uid').set({
      displayName: 'Alice',
      selectedTheme: 'CRIMSON_BLACK',
      dataSaverEnabled: false
    })
  );
  await assertSucceeds(
    aliceDb.doc('users/alice_uid/my_list/m_1').set({
      titleId: 'm_1',
      title: 'Admin Movie'
    })
  );
  await assertSucceeds(
    aliceDb.doc('users/alice_uid/watch_history/m_1').set({
      titleId: 'm_1',
      title: 'Admin Movie',
      positionMs: 12000,
      durationMs: 60000
    })
  );

  await assertFails(bobDb.doc('users/alice_uid').get());
  await assertFails(bobDb.doc('users/alice_uid/my_list/m_1').get());
  await assertFails(
    bobDb.doc('users/alice_uid/watch_history/m_1').set({
      titleId: 'm_1',
      title: 'Tampered',
      positionMs: 0,
      durationMs: 100
    })
  );
});

test('Users can submit valid unresolved broken-link reports while only verified admin can read or resolve them', async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const regularDb = testEnv.authenticatedContext('alice_uid', {
    email: 'alice@example.com',
    email_verified: true
  }).firestore();
  const adminDb = testEnv.authenticatedContext('admin_uid', {
    email: 'chanelentertainment93@gmail.com',
    email_verified: true
  }).firestore();

  await assertSucceeds(
    unauthDb.doc('reports/r_1').set({
      contentId: 'm_1',
      collection: 'movies',
      contentTitle: 'Admin Movie',
      failedUrl: 'https://example.com/broken.m3u8',
      description: 'Video not loading',
      resolved: false
    })
  );

  await assertFails(unauthDb.collection('reports').get());
  await assertFails(regularDb.collection('reports').get());
  await assertFails(regularDb.doc('reports/r_1').update({ resolved: true }));
  await assertSucceeds(adminDb.collection('reports').get());
  await assertSucceeds(adminDb.doc('reports/r_1').update({ resolved: true, updatedUrl: 'https://example.com/fixed.m3u8' }));
});

