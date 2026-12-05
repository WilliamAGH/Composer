import { derived, writable, get } from "svelte/store";
import { computeMailboxCounts } from "../services/emailUtils";
import { filterEmailsByMailbox } from "../services/mailboxFiltering";
import {
  fetchMailboxStateSnapshot,
  moveMailboxMessage,
  type MailboxStateSnapshot,
  type MessageMoveResult,
} from "../services/mailboxStateClient";
import {
  normalizeMessages,
  normalizeDraftMessage,
  normalizeEffectiveFolderMap,
  normalizeFolderId,
  mergeLabelsWithFolder,
  deriveFolderFromLabels,
  resolveFolderFromMap,
  type FrontendEmailMessage,
} from "./mailboxFolderLabels";

type Message = FrontendEmailMessage;
type FolderMap = Record<string, string>;
type InitialMailboxSnapshot = MailboxStateSnapshot | MessageMoveResult | null;

/** Shape for draft session data passed to saveDraftSession. */
interface DraftSessionInput {
  id: string;
  to?: string;
  subject?: string;
  body?: string;
}

/**
 * Creates the mailbox layout store that tracks message payloads, folder placements, drafts, and drawer UI.
 * Every move/archive/delete call funnels through this store to keep optimistic updates and server responses aligned.
 */
export function createMailboxLayoutStore(
  initialEmails: unknown[] = [],
  initialFolderCounts: Record<string, number> | null = null,
  initialEffectiveFolders: FolderMap | null = null,
) {
  const normalizedInitial = normalizeMessages(initialEmails);
  const emails = writable<Message[]>(normalizedInitial);
  const initialEffectiveMap = normalizeEffectiveFolderMap(
    initialEffectiveFolders,
    normalizedInitial,
  );
  const selectedEmailId = writable<string | null>(null);
  const mailbox = writable("inbox");
  const search = writable("");
  const sidebarOpen = writable(true);
  const drawerMode = writable(false);
  const drawerVisible = writable(false);
  const messagePlacements = writable<Record<string, string>>({});
  const mailboxCounts = writable<Record<string, number>>(
    initialFolderCounts ?? computeMailboxCounts(normalizedInitial),
  );
  const messageFolders = writable(initialEffectiveMap);
  const pendingMoves = writable<Set<string>>(new Set());
  const moveErrors = writable<Record<string, string>>({});

  const filteredEmails = derived(
    [emails, mailbox, search, messageFolders],
    ([$emails, $mailbox, $search, $folders]) =>
      filterEmailsByMailbox($emails, $mailbox, $search, (email) =>
        resolveFolderFromMap($folders, email),
      ),
  );
  const selectedEmail = derived(
    [emails, selectedEmailId],
    ([$emails, $selectedId]) => $emails.find((email) => email.id === $selectedId) || null,
  );

  /**
   * Replaces the entire mailbox contents with a snapshot from the backend.
   */
  function initializeSnapshot(snapshot: InitialMailboxSnapshot) {
    if (!snapshot) return;
    const sourceEmails = Array.isArray(snapshot.emails) ? snapshot.emails : snapshot.messages || [];
    const nextEmails = normalizeMessages(sourceEmails);
    emails.set(nextEmails);
    selectedEmailId.set(snapshot.selectedEmailId || null);
    if (snapshot.folderCounts) {
      mailboxCounts.set(snapshot.folderCounts);
    }
    if (snapshot.placements) {
      messagePlacements.set(snapshot.placements);
    }
    if (snapshot.effectiveFolders) {
      setEffectiveFolders(snapshot.effectiveFolders, nextEmails);
    } else {
      setEffectiveFolders(null, nextEmails);
    }
  }

  /**
   * Normalizes raw email payloads and recalculates folder counters.
   */
  function hydrateEmails(nextEmails: unknown[], effectiveFoldersOverride: FolderMap | null = null) {
    const normalized = normalizeMessages(nextEmails);
    emails.set(normalized);
    mailboxCounts.set(computeMailboxCounts(normalized));
    setEffectiveFolders(effectiveFoldersOverride, normalized);
  }

  /**
   * Marks an email as selected (and read) inside the local store.
   */
  function selectEmailById(id: string | null) {
    selectedEmailId.set(id);
    if (!id) return;
    emails.update((list) =>
      list.map((email) => (email.id === id ? { ...email, read: true } : email)),
    );
  }

  /**
   * Switches the active mailbox (used when clicking sidebar folders).
   */
  function selectMailbox(target: string) {
    mailbox.set(target);
  }

  /**
   * Updates the in-memory search query; derived lists react automatically.
   */
  function setSearch(value: string) {
    search.set(value);
  }

  /**
   * Flips the sidebar visibility for desktop layouts.
   */
  function toggleSidebar() {
    sidebarOpen.update((open) => !open);
  }

  /**
   * Hard-sets sidebar visibility (used by responsive breakpoints).
   */
  function setSidebarOpen(open: boolean) {
    sidebarOpen.set(open);
  }

  /**
   * Enables/disables drawer mode for tablet/mobile breakpoints.
   */
  function setDrawerMode(isDrawer: boolean) {
    drawerMode.update((current) => {
      if (current === isDrawer) {
        return current;
      }
      if (!isDrawer) {
        drawerVisible.set(false);
      } else {
        sidebarOpen.set(true);
      }
      return isDrawer;
    });
  }

  /**
   * Shows or hides the drawer overlay on mobile/tablet.
   */
  function setDrawerVisible(visible: boolean) {
    drawerVisible.set(visible);
  }

  function openDrawer() {
    setDrawerVisible(true);
  }

  function closeDrawer() {
    setDrawerVisible(false);
  }

  /**
   * Applies folder changes optimistically for a single message.
   */
  function applyMailboxMove(messageId: string, targetMailbox: string) {
    updateEmailsAndCounts((list) =>
      list.map((entry) =>
        entry.id === messageId
          ? { ...entry, labels: mergeLabelsWithFolder(entry.labels || [], targetMailbox) }
          : entry,
      ),
    );
    updateFolderMapping(messageId, targetMailbox);
    updatePlacementForMessage(messageId, targetMailbox);
  }

  /**
   * Applies the server's authoritative snapshot after a move completes.
   */
  function reconcileMailboxMoveResult(payload: InitialMailboxSnapshot) {
    if (!payload) return;
    if (payload.messages) {
      hydrateEmails(payload.messages, payload.effectiveFolders || null);
    }
    if (payload.folderCounts) {
      mailboxCounts.set(payload.folderCounts);
    }
    if (payload.placements) {
      messagePlacements.set(payload.placements);
    }
    if (!payload.messages && payload.effectiveFolders) {
      setEffectiveFolders(payload.effectiveFolders);
    }
  }

  /**
   * Hydrates the current mailbox from the backend snapshot (emails + active selection).
   */
  /**
   * Retrieves the snapshot for the requested mailbox and seeds the store.
   */
  async function loadMailboxState(mailboxId: string) {
    if (!mailboxId) return null;
    const validationResult = await fetchMailboxStateSnapshot(mailboxId);
    if (!validationResult.success) {
      // Validation failure already logged by fetchMailboxStateSnapshot
      return null;
    }
    const snapshot = validationResult.data;
    if (snapshot.messages) {
      hydrateEmails(snapshot.messages, snapshot.effectiveFolders || null);
    } else if (snapshot.effectiveFolders) {
      setEffectiveFolders(snapshot.effectiveFolders);
    }
    if (snapshot.folderCounts) {
      mailboxCounts.set(snapshot.folderCounts);
    }
    if (snapshot.placements) {
      messagePlacements.set(snapshot.placements);
    }
    if (!snapshot.messages && !snapshot.effectiveFolders) {
      setEffectiveFolders(null);
    }
    return snapshot;
  }

  /**
   * Calls the move endpoint while keeping optimistic UI in sync.
   */
  async function moveMessageRemote({
    mailboxId,
    messageId,
    targetFolderId,
  }: {
    mailboxId: string;
    messageId: string;
    targetFolderId: string;
  }) {
    if (!mailboxId || !messageId || !targetFolderId) return null;
    if (get(pendingMoves).has(messageId)) return null;
    const previousMessage = get(emails).find((entry) => entry.id === messageId) || null;
    const previousLabels = previousMessage ? [...(previousMessage.labels || [])] : null;
    const previousFolderId = resolveFolderForMessage(previousMessage);
    markMovePending(messageId);
    applyMailboxMove(messageId, targetFolderId);
    try {
      const validationResult = await moveMailboxMessage({ mailboxId, messageId, targetFolderId });
      if (!validationResult.success) {
        // Validation failure already logged - revert optimistic update
        if (previousLabels) {
          revertMailboxMove(messageId, previousLabels, previousFolderId);
        }
        registerMoveError(messageId, "Server response validation failed");
        return null;
      }
      const moveResult = validationResult.data;
      reconcileMailboxMoveResult(moveResult);
      clearMovePending(messageId);
      return moveResult;
    } catch (error) {
      if (previousLabels) {
        revertMailboxMove(messageId, previousLabels, previousFolderId);
      }
      const message = error instanceof Error ? error.message : "Unable to move message.";
      registerMoveError(messageId, message);
      throw error;
    }
  }

  /**
   * Persists an in-progress compose window as a draft entry.
   */
  function saveDraftSession(draft: DraftSessionInput | null) {
    if (!draft || !draft.id) return;
    const normalizedDraft = normalizeDraftMessage(draft);
    updateEmailsAndCounts((list) => {
      const index = list.findIndex((entry) => entry.id === normalizedDraft.id);
      if (index === -1) {
        return [normalizedDraft, ...list];
      }
      const next = [...list];
      next[index] = { ...next[index], ...normalizedDraft };
      return next;
    });
    updateFolderMapping(draft.id, "drafts");
    updatePlacementForMessage(draft.id, "drafts");
  }

  /**
   * Re-labels a draft as sent once the user clicks Send (SMTP coming later).
   */
  function markDraftAsSent(draftId: string | null) {
    if (!draftId) return;
    updateEmailsAndCounts((list) =>
      list.map((entry) =>
        entry.id === draftId
          ? { ...entry, labels: mergeLabelsWithFolder(entry.labels || [], "sent") }
          : entry,
      ),
    );
    updateFolderMapping(draftId, "sent");
    updatePlacementForMessage(draftId, "sent");
  }

  /**
   * Drops the draft from the mailbox (used by compose delete button).
   */
  function deleteDraftMessage(draftId: string | null) {
    if (!draftId) return;
    updateEmailsAndCounts((list) => list.filter((entry) => entry.id !== draftId));
    messagePlacements.update((map) => {
      const next = { ...map };
      delete next[draftId];
      return next;
    });
    removeFolderMapping(draftId);
  }

  /**
   * Returns the effective folder for a message, factoring in session placements.
   */
  function resolveFolderForMessage(message: Message | null) {
    if (!message) return "inbox";
    const folders = get(messageFolders);
    return resolveFolderFromMap(folders, message);
  }

  function updateEmailsAndCounts(updater: (list: Message[]) => Message[]) {
    let nextList: Message[] = [];
    emails.update((list) => {
      nextList = updater(list);
      return nextList;
    });
    mailboxCounts.set(computeMailboxCounts(nextList));
    return nextList;
  }

  function updatePlacementForMessage(messageId: string, targetFolderId: string | null) {
    messagePlacements.update((map) => {
      const next = { ...map };
      if (!targetFolderId || targetFolderId === "inbox") {
        delete next[messageId];
      } else {
        next[messageId] = targetFolderId;
      }
      return next;
    });
  }

  function updateFolderMapping(messageId: string | null, folderId: string | null) {
    if (!messageId) return;
    messageFolders.update((current) => {
      const next = { ...current };
      next[messageId] = normalizeFolderId(folderId);
      return next;
    });
  }

  function removeFolderMapping(messageId: string | null) {
    if (!messageId) return;
    messageFolders.update((current) => {
      const next = { ...current };
      delete next[messageId];
      return next;
    });
  }

  function revertMailboxMove(messageId: string, labels: string[], previousFolderId = "inbox") {
    updateEmailsAndCounts((list) =>
      list.map((entry) => (entry.id === messageId ? { ...entry, labels: [...labels] } : entry)),
    );
    updateFolderMapping(messageId, previousFolderId);
    updatePlacementForMessage(messageId, deriveFolderFromLabels(labels));
  }

  function markMovePending(messageId: string) {
    pendingMoves.update((current) => {
      const next = new Set(current);
      next.add(messageId);
      return next;
    });
    moveErrors.update((map) => {
      if (!map[messageId]) return map;
      const next = { ...map };
      delete next[messageId];
      return next;
    });
  }

  function clearMovePending(messageId: string) {
    pendingMoves.update((current) => {
      const next = new Set(current);
      next.delete(messageId);
      return next;
    });
  }

  function registerMoveError(messageId: string, message: string) {
    clearMovePending(messageId);
    moveErrors.update((map) => ({ ...map, [messageId]: message }));
  }

  function setEffectiveFolders(
    folderMap: FolderMap | null,
    referenceList: Message[] | null = null,
  ) {
    const reference = Array.isArray(referenceList) ? referenceList : get(emails);
    messageFolders.set(normalizeEffectiveFolderMap(folderMap, reference));
  }

  return {
    stores: {
      emails: { subscribe: emails.subscribe },
      selectedEmail,
      mailbox,
      search,
      sidebarOpen,
      drawerMode,
      drawerVisible,
      messagePlacements,
      mailboxCounts,
      filteredEmails,
      pendingMoves: { subscribe: pendingMoves.subscribe },
      moveErrors: { subscribe: moveErrors.subscribe },
    },
    initializeSnapshot,
    hydrateEmails,
    selectEmailById,
    selectMailbox,
    setSearch,
    toggleSidebar,
    setSidebarOpen,
    setDrawerMode,
    setDrawerVisible,
    openDrawer,
    closeDrawer,
    loadMailboxState,
    moveMessageRemote,
    saveDraftSession,
    markDraftAsSent,
    deleteDraftMessage,
    resolveFolderForMessage,
  };
}
