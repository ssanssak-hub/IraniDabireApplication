package com.example.persianfontkeyboard.dictionary

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollabPermissionsTest {
    private val guest = CollabActor("", isOwner = false, isSuper = false)
    private val user = CollabActor("u1", isOwner = false, isSuper = false)
    private val owner = CollabActor("o1", isOwner = true, isSuper = false)
    private val admin = CollabActor("a1", isOwner = false, isSuper = true)

    @Test fun addWordNeedsOpenDictionaryForOthers() {
        assertTrue(CollabPermissions.canAddWord(true, user))
        assertFalse(CollabPermissions.canAddWord(false, user))
        assertTrue(CollabPermissions.canAddWord(false, owner))
        assertTrue(CollabPermissions.canAddWord(false, admin))
        assertFalse(CollabPermissions.canAddWord(true, guest))
    }

    @Test fun lockedWordOnlyOwnerOrAdminCanEdit() {
        assertTrue(CollabPermissions.canEditWord(true, false, "", user))
        assertFalse(CollabPermissions.canEditWord(true, true, CollabLockRole.OWNER, user))
        assertTrue(CollabPermissions.canEditWord(true, true, CollabLockRole.OWNER, owner))
        assertTrue(CollabPermissions.canEditWord(true, true, CollabLockRole.OWNER, admin))
        assertFalse(CollabPermissions.canEditWord(true, true, CollabLockRole.SUPER, owner))
        assertTrue(CollabPermissions.canEditWord(true, true, CollabLockRole.SUPER, admin))
        assertFalse(CollabPermissions.canEditWord(false, false, "", user))
    }

    @Test fun lockAndUnlockHierarchy() {
        assertFalse(CollabPermissions.canLock(false, "", user))
        assertTrue(CollabPermissions.canLock(false, "", owner))
        assertFalse(CollabPermissions.canLock(true, CollabLockRole.SUPER, owner))
        assertTrue(CollabPermissions.canUnlock(CollabLockRole.OWNER, owner))
        assertFalse(CollabPermissions.canUnlock(CollabLockRole.SUPER, owner))
        assertTrue(CollabPermissions.canUnlock(CollabLockRole.SUPER, admin))
        assertFalse(CollabPermissions.canUnlock(CollabLockRole.OWNER, user))
    }

    @Test fun deleteRules() {
        assertTrue(CollabPermissions.canDeleteWord(true, false, "", "u1", user))
        assertFalse(CollabPermissions.canDeleteWord(true, false, "", "other", user))
        assertFalse(CollabPermissions.canDeleteWord(true, true, CollabLockRole.OWNER, "u1", user))
        assertTrue(CollabPermissions.canDeleteWord(true, false, "", "u1", owner))
        assertFalse(CollabPermissions.canDeleteWord(true, true, CollabLockRole.SUPER, "u1", owner))
        assertTrue(CollabPermissions.canDeleteWord(true, true, CollabLockRole.SUPER, "u1", admin))
    }

    @Test fun metaOnlyOwnerOrAdmin() {
        assertFalse(CollabPermissions.canEditMeta(user))
        assertTrue(CollabPermissions.canEditMeta(owner))
        assertTrue(CollabPermissions.canEditMeta(admin))
    }
}
