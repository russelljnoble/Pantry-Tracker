import { readFileSync } from 'node:fs';
import { after, before, beforeEach, test } from 'node:test';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  arrayRemove, arrayUnion, collection, deleteDoc, doc, getDoc, getDocs, setDoc, updateDoc,
} from 'firebase/firestore';

const CODE = 'ABCD2345';
let env;
const as = (uid) => env.authenticatedContext(uid).firestore();
const home = (db, code = CODE) => doc(db, 'households', code);
const milk = (db) => doc(db, 'households', CODE, 'items', 'milk');
const fresh = (uid) => ({ members: [uid], nextCleanup: null, cleanupEveryDays: 7 });

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-pantry', firestore: { rules: readFileSync('../firestore.rules', 'utf8') },
  });
});
beforeEach(async () => {
  await env.clearFirestore();
  await setDoc(home(as('ann')), fresh('ann'));
  await setDoc(milk(as('ann')), { name: 'Milk' });
});
after(() => env.cleanup());

test('strangers cannot see or change items', async () => {
  for (const db of [as('eve'), env.unauthenticatedContext().firestore()]) {
    await assertFails(getDoc(milk(db)));
    await assertFails(getDocs(collection(db, 'households', CODE, 'items')));
    await assertFails(setDoc(milk(db), { name: 'Bad' }));
    await assertFails(deleteDoc(milk(db)));
    await assertFails(updateDoc(home(db), { cleanupEveryDays: 14 }));
  }
});

test('households cannot be listed', () => assertFails(getDocs(collection(as('ann'), 'households'))));

test('joining gives full access to items', async () => {
  const bob = as('bob');
  await assertSucceeds(getDoc(home(bob)));
  await assertSucceeds(updateDoc(home(bob), { members: arrayUnion('bob') }));
  await assertSucceeds(getDocs(collection(bob, 'households', CODE, 'items')));
  await assertSucceeds(setDoc(milk(bob), { name: 'Oat milk', quantity: 2 }));
  await assertSucceeds(updateDoc(home(bob), { nextCleanup: 20000, cleanupEveryDays: 14 }));
  await assertSucceeds(deleteDoc(milk(bob)));
});

test('leaving removes access', async () => {
  const bob = as('bob');
  await updateDoc(home(bob), { members: arrayUnion('bob') });
  await assertSucceeds(updateDoc(home(bob), { members: arrayRemove('bob') }));
  await assertFails(getDoc(milk(bob)));
});

test('nobody can add or remove someone else', async () => {
  await assertFails(updateDoc(home(as('eve')), { members: arrayUnion('eve', 'mal') }));
  await assertFails(updateDoc(home(as('eve')), { members: ['eve'] }));
  await updateDoc(home(as('bob')), { members: arrayUnion('bob') });
  await assertFails(updateDoc(home(as('bob')), { members: arrayRemove('ann') }));
});

test('households cannot be replaced, deleted or created badly', async () => {
  const eve = as('eve');
  await assertFails(setDoc(home(eve), fresh('eve')));
  await assertFails(deleteDoc(home(as('ann'))));
  await assertFails(setDoc(home(eve, 'short'), fresh('eve')));
  await assertFails(setDoc(home(eve, 'WXYZ2345'), fresh('ann')));
  await assertFails(setDoc(home(eve, 'WXYZ2345'), { ...fresh('eve'), extra: 1 }));
  await assertFails(setDoc(milk(as('ann')), { name: 'Milk', extra: 1 }));
});

test('history is for members only, and has a fixed shape', async () => {
  const entry = (db) => doc(db, 'households', CODE, 'history', 'one');
  const used = { name: 'Milk', category: 'Dairy & eggs', used: true, quantity: 1, day: 20000 };
  await assertSucceeds(setDoc(entry(as('ann')), used));
  await assertFails(setDoc(entry(as('ann')), { ...used, extra: 1 }));
  await assertFails(setDoc(entry(as('ann')), { ...used, used: 'yes' }));
  const bob = as('bob');
  await assertFails(getDoc(entry(bob)));
  await assertFails(setDoc(entry(bob), used));
  await assertFails(deleteDoc(entry(bob)));
  await updateDoc(home(bob), { members: arrayUnion('bob') });
  await assertSucceeds(getDocs(collection(bob, 'households', CODE, 'history')));
  await assertSucceeds(deleteDoc(entry(bob)));
});

test('the shopping list and opened items are for members, with a fixed shape', async () => {
  const entry = (db) => doc(db, 'households', CODE, 'shopping', 'one');
  const bread = { name: 'Bread', category: 'Bakery', quantity: 1, ticked: false };
  await assertSucceeds(setDoc(entry(as('ann')), bread));
  await assertSucceeds(updateDoc(entry(as('ann')), { ticked: true }));
  await assertFails(setDoc(entry(as('ann')), { ...bread, extra: 1 }));
  await assertFails(setDoc(entry(as('ann')), { ...bread, quantity: 'two' }));
  await assertFails(getDoc(entry(as('bob'))));
  await assertFails(setDoc(entry(as('bob')), bread));
  await assertSucceeds(setDoc(milk(as('ann')), { name: 'Milk', openedDay: 20000, sealedExpiryDay: null, estimated: false }));
});
