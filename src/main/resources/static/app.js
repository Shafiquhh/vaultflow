(() => {
    const state = {
        users: [],
        activeWalletId: null,
        transactions: [],
        scope: 'wallet', // 'wallet' | 'all'
        typeFilter: 'ALL', // 'ALL' | 'TRANSFER' | 'ADD_FUNDS'
        pendingTransfer: null
    };

    const inrFormatter = new Intl.NumberFormat('en-IN', {
        style: 'currency',
        currency: 'INR',
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
    });

    const el = {
        userList: document.getElementById('userList'),
        accountCount: document.getElementById('accountCount'),
        activeUserLabel: document.getElementById('activeUserLabel'),
        activeWalletChip: document.getElementById('activeWalletChip'),
        activeBalance: document.getElementById('activeBalance'),
        activeEmail: document.getElementById('activeEmail'),
        lastUpdated: document.getElementById('lastUpdated'),
        receiverSelect: document.getElementById('receiverSelect'),
        addFundsForm: document.getElementById('addFundsForm'),
        addAmount: document.getElementById('addAmount'),
        addDescription: document.getElementById('addDescription'),
        addFundsSubmit: document.getElementById('addFundsSubmit'),
        transferForm: document.getElementById('transferForm'),
        transferAmount: document.getElementById('transferAmount'),
        transferDescription: document.getElementById('transferDescription'),
        transferSubmit: document.getElementById('transferSubmit'),
        transactionList: document.getElementById('transactionList'),
        historySubtitle: document.getElementById('historySubtitle'),
        scopeWalletBtn: document.getElementById('scopeWalletBtn'),
        scopeAllBtn: document.getElementById('scopeAllBtn'),
        refreshBtn: document.getElementById('refreshBtn'),
        jumpAddFunds: document.getElementById('jumpAddFunds'),
        jumpTransfer: document.getElementById('jumpTransfer'),
        addFundsCard: document.getElementById('addFundsCard'),
        transferCard: document.getElementById('transferCard'),
        confirmModal: document.getElementById('confirmModal'),
        modalCloseBtn: document.getElementById('modalCloseBtn'),
        cancelTransferBtn: document.getElementById('cancelTransferBtn'),
        confirmTransferBtn: document.getElementById('confirmTransferBtn'),
        confirmFrom: document.getElementById('confirmFrom'),
        confirmTo: document.getElementById('confirmTo'),
        confirmAmount: document.getElementById('confirmAmount'),
        confirmNoteRow: document.getElementById('confirmNoteRow'),
        confirmNote: document.getElementById('confirmNote'),
        toastContainer: document.getElementById('toastContainer')
    };

    function formatCurrency(value) {
        const num = Number(value);
        if (!Number.isFinite(num)) return '₹0.00';
        return inrFormatter.format(num);
    }

    function formatTimestamp(isoString) {
        if (!isoString) return '—';
        const date = new Date(isoString);
        if (Number.isNaN(date.getTime())) return isoString;
        return new Intl.DateTimeFormat('en-IN', {
            day: '2-digit',
            month: 'short',
            year: 'numeric',
            hour: '2-digit',
            minute: '2-digit'
        }).format(date);
    }

    function escapeHtml(value) {
        const div = document.createElement('div');
        div.textContent = value == null ? '' : String(value);
        return div.innerHTML;
    }

    function getInitials(name) {
        if (!name) return '?';
        return name
            .trim()
            .split(/\s+/)
            .slice(0, 2)
            .map((part) => part[0].toUpperCase())
            .join('');
    }

    function showToast(message, isError = false) {
        const toast = document.createElement('div');
        toast.className = isError ? 'toast error' : 'toast';
        toast.textContent = message;
        el.toastContainer.appendChild(toast);
        window.setTimeout(() => {
            toast.remove();
        }, 4200);
    }

    async function apiRequest(url, options = {}) {
        const response = await fetch(url, {
            headers: {
                'Content-Type': 'application/json',
                ...(options.headers || {})
            },
            ...options
        });

        let payload = null;
        const contentType = response.headers.get('content-type') || '';
        if (contentType.includes('application/json')) {
            payload = await response.json();
        }

        if (!response.ok) {
            const message =
                (payload && payload.message) ||
                `Request failed with status ${response.status}`;
            throw new Error(message);
        }

        return payload;
    }

    function getActiveUser() {
        return state.users.find((u) => u.walletId === state.activeWalletId) || null;
    }

    async function loadUsers(preserveSelection = true) {
        const users = await apiRequest('/api/users');
        state.users = Array.isArray(users) ? users : [];

        if (!preserveSelection || !state.users.some((u) => u.walletId === state.activeWalletId)) {
            state.activeWalletId = state.users.length > 0 ? state.users[0].walletId : null;
        }

        renderUsers();
        renderReceiverOptions();
    }

    async function loadActiveWalletBalance() {
        if (!state.activeWalletId) {
            el.activeUserLabel.textContent = 'No wallet available';
            el.activeWalletChip.textContent = 'Wallet #—';
            el.activeBalance.textContent = '₹0.00';
            el.activeEmail.textContent = '—';
            return;
        }

        const wallet = await apiRequest(`/api/wallets/${state.activeWalletId}/balance`);
        el.activeUserLabel.textContent = wallet.userName;
        el.activeWalletChip.textContent = `Wallet #${wallet.walletId}`;
        el.activeBalance.textContent = formatCurrency(wallet.balance);
        el.activeEmail.textContent = wallet.userEmail;
        el.lastUpdated.textContent = wallet.updatedAt
            ? `Updated ${formatTimestamp(wallet.updatedAt)}`
            : 'Simulated INR';
    }

    async function loadTransactions() {
        if (state.scope === 'wallet' && !state.activeWalletId) {
            state.transactions = [];
            renderTransactions();
            return;
        }

        const url =
            state.scope === 'all'
                ? '/api/transactions'
                : `/api/wallets/${state.activeWalletId}/transactions`;

        const activeUser = getActiveUser();
        el.historySubtitle.textContent =
            state.scope === 'all'
                ? 'All activity across demo wallets'
                : `Recent activity for ${activeUser ? activeUser.name : 'selected wallet'}`;

        const data = await apiRequest(url);
        state.transactions = Array.isArray(data) ? data : [];
        renderTransactions();
    }

    async function refreshAll(showFeedback = false) {
        el.refreshBtn.disabled = true;
        try {
            await loadUsers(true);
            await Promise.all([loadActiveWalletBalance(), loadTransactions()]);
            if (showFeedback) {
                showToast('Balances and transactions refreshed.');
            }
        } catch (err) {
            showToast(err.message || 'Failed to load wallet data.', true);
            el.transactionList.innerHTML = `
                <div class="empty-state">
                    <p class="empty-title">Unable to load data</p>
                    <p class="empty-desc">${escapeHtml(err.message)}</p>
                </div>`;
        } finally {
            el.refreshBtn.disabled = false;
        }
    }

    function renderUsers() {
        el.accountCount.textContent = `${state.users.length} demo ${state.users.length === 1 ? 'account' : 'accounts'}`;

        if (state.users.length === 0) {
            el.userList.innerHTML = `
                <div class="empty-state">
                    <p class="empty-title">No demo accounts found</p>
                    <p class="empty-desc">Verify the backend demo initializer is enabled.</p>
                </div>`;
            return;
        }

        el.userList.innerHTML = state.users
            .map((user) => {
                const isActive = user.walletId === state.activeWalletId;
                return `
                    <button
                        type="button"
                        class="user-pill ${isActive ? 'active' : ''}"
                        data-wallet-id="${user.walletId}"
                        aria-pressed="${isActive}"
                    >
                        <span class="user-avatar">${escapeHtml(getInitials(user.name))}</span>
                        <span class="user-pill-info">
                            <span class="user-pill-name">
                                <span>${escapeHtml(user.name)}</span>
                                <span class="user-pill-wallet">#${user.walletId}</span>
                            </span>
                            <span class="user-pill-balance">${escapeHtml(formatCurrency(user.balance))}</span>
                        </span>
                    </button>`;
            })
            .join('');

        el.userList.querySelectorAll('.user-pill').forEach((btn) => {
            btn.addEventListener('click', async () => {
                const selectedId = Number(btn.dataset.walletId);
                if (selectedId === state.activeWalletId) return;
                state.activeWalletId = selectedId;
                renderUsers();
                renderReceiverOptions();
                try {
                    await Promise.all([loadActiveWalletBalance(), loadTransactions()]);
                } catch (err) {
                    showToast(err.message, true);
                }
            });
        });
    }

    function renderReceiverOptions() {
        const currentValue = el.receiverSelect.value;
        const recipients = state.users.filter((u) => u.walletId !== state.activeWalletId);

        el.receiverSelect.innerHTML =
            '<option value="">Select recipient…</option>' +
            recipients
                .map(
                    (user) =>
                        `<option value="${user.walletId}">${escapeHtml(user.name)} (Wallet #${user.walletId} — ${escapeHtml(formatCurrency(user.balance))})</option>`
                )
                .join('');

        if (recipients.some((u) => String(u.walletId) === currentValue)) {
            el.receiverSelect.value = currentValue;
        }
    }

    function renderTransactions() {
        const filtered = state.transactions.filter((tx) =>
            state.typeFilter === 'ALL' ? true : tx.type === state.typeFilter
        );

        if (filtered.length === 0) {
            el.transactionList.innerHTML = `
                <div class="empty-state">
                    <p class="empty-title">No transactions yet</p>
                    <p class="empty-desc">Add demo funds or send a transfer to see live activity here.</p>
                </div>`;
            return;
        }

        el.transactionList.innerHTML = filtered
            .map((tx) => {
                const isDeposit = tx.type === 'ADD_FUNDS';
                const isOutgoing =
                    !isDeposit &&
                    state.scope === 'wallet' &&
                    tx.senderWalletId === state.activeWalletId;
                const isIncoming =
                    !isDeposit &&
                    state.scope === 'wallet' &&
                    tx.receiverWalletId === state.activeWalletId;

                let iconClass = 'incoming';
                let iconGlyph = '↓';
                let amountClass = 'neutral';
                let amountPrefix = '';
                let title = `${tx.senderName} → ${tx.receiverName}`;

                if (isDeposit) {
                    iconClass = 'deposit';
                    iconGlyph = '+';
                    amountClass = 'positive';
                    amountPrefix = '+';
                    title = state.scope === 'all'
                        ? `Deposit to ${tx.receiverName}`
                        : 'Simulated Funds Added';
                } else if (isOutgoing) {
                    iconClass = 'outgoing';
                    iconGlyph = '↑';
                    amountClass = 'negative';
                    amountPrefix = '-';
                    title = `Sent to ${tx.receiverName}`;
                } else if (isIncoming) {
                    iconClass = 'incoming';
                    iconGlyph = '↓';
                    amountClass = 'positive';
                    amountPrefix = '+';
                    title = `Received from ${tx.senderName}`;
                }

                const badgeClass = isDeposit ? 'add_funds' : 'transfer';
                const badgeLabel = isDeposit ? 'DEPOSIT' : 'TRANSFER';
                const routeMeta = isDeposit
                    ? `To Wallet #${tx.receiverWalletId}`
                    : `#${tx.senderWalletId} → #${tx.receiverWalletId}`;

                return `
                    <article class="tx-item">
                        <div class="tx-icon ${iconClass}" aria-hidden="true">${iconGlyph}</div>
                        <div class="tx-body">
                            <div class="tx-top">
                                <span class="tx-title">${escapeHtml(title)}</span>
                                <span class="tx-amount ${amountClass}">${amountPrefix}${escapeHtml(formatCurrency(tx.amount))}</span>
                            </div>
                            <p class="tx-desc">${escapeHtml(tx.description || routeMeta)}</p>
                            <div class="tx-meta">
                                <span>
                                    <span class="tx-badge ${badgeClass}">${badgeLabel}</span>
                                    &nbsp;${escapeHtml(routeMeta)}
                                </span>
                                <time datetime="${escapeHtml(tx.createdAt)}">${escapeHtml(formatTimestamp(tx.createdAt))}</time>
                            </div>
                        </div>
                    </article>`;
            })
            .join('');
    }

    function parsePositiveAmount(rawValue) {
        const num = Number(rawValue);
        if (!rawValue || !Number.isFinite(num) || num <= 0) {
            throw new Error('Please enter an amount greater than zero.');
        }
        return num.toFixed(2);
    }

    async function handleAddFunds(event) {
        event.preventDefault();
        if (!state.activeWalletId) {
            showToast('Please select a wallet first.', true);
            return;
        }

        let amount;
        try {
            amount = parsePositiveAmount(el.addAmount.value.trim());
        } catch (err) {
            showToast(err.message, true);
            el.addAmount.focus();
            return;
        }

        const description = el.addDescription.value.trim();
        el.addFundsSubmit.disabled = true;
        el.addFundsSubmit.textContent = 'Adding funds…';

        try {
            const tx = await apiRequest(`/api/wallets/${state.activeWalletId}/add-funds`, {
                method: 'POST',
                body: JSON.stringify({
                    amount: Number(amount),
                    description: description || null
                })
            });
            el.addFundsForm.reset();
            showToast(`Added ${formatCurrency(tx.amount)} to ${tx.receiverName}'s wallet.`);
            await refreshAll(false);
        } catch (err) {
            showToast(err.message, true);
        } finally {
            el.addFundsSubmit.disabled = false;
            el.addFundsSubmit.textContent = 'Add Simulated Funds';
        }
    }

    function handleTransferSubmit(event) {
        event.preventDefault();
        const sender = getActiveUser();
        if (!sender) {
            showToast('Please select a sender wallet first.', true);
            return;
        }

        const receiverWalletId = Number(el.receiverSelect.value);
        if (!receiverWalletId) {
            showToast('Please select a recipient wallet.', true);
            el.receiverSelect.focus();
            return;
        }

        if (receiverWalletId === sender.walletId) {
            showToast('Cannot transfer money to the same wallet.', true);
            return;
        }

        let amount;
        try {
            amount = parsePositiveAmount(el.transferAmount.value.trim());
        } catch (err) {
            showToast(err.message, true);
            el.transferAmount.focus();
            return;
        }

        const receiver = state.users.find((u) => u.walletId === receiverWalletId);
        const description = el.transferDescription.value.trim();

        state.pendingTransfer = {
            senderWalletId: sender.walletId,
            receiverWalletId,
            amount: Number(amount),
            description: description || null
        };

        el.confirmFrom.textContent = `${sender.name} (Wallet #${sender.walletId})`;
        el.confirmTo.textContent = receiver
            ? `${receiver.name} (Wallet #${receiver.walletId})`
            : `Wallet #${receiverWalletId}`;
        el.confirmAmount.textContent = formatCurrency(amount);
        if (description) {
            el.confirmNoteRow.style.display = 'flex';
            el.confirmNote.textContent = description;
        } else {
            el.confirmNoteRow.style.display = 'none';
        }

        el.confirmModal.classList.remove('hidden');
    }

    function closeConfirmModal() {
        el.confirmModal.classList.add('hidden');
        state.pendingTransfer = null;
    }

    async function executeConfirmedTransfer() {
        if (!state.pendingTransfer) return;

        el.confirmTransferBtn.disabled = true;
        el.confirmTransferBtn.textContent = 'Processing…';

        try {
            const tx = await apiRequest('/api/wallets/transfer', {
                method: 'POST',
                body: JSON.stringify(state.pendingTransfer)
            });
            closeConfirmModal();
            el.transferForm.reset();
            showToast(
                `Sent ${formatCurrency(tx.amount)} from ${tx.senderName} to ${tx.receiverName}.`
            );
            await refreshAll(false);
        } catch (err) {
            closeConfirmModal();
            showToast(err.message, true);
        } finally {
            el.confirmTransferBtn.disabled = false;
            el.confirmTransferBtn.textContent = 'Confirm & Send';
        }
    }

    function pulseCard(card) {
        card.scrollIntoView({ behavior: 'smooth', block: 'center' });
        card.classList.add('highlight');
        window.setTimeout(() => card.classList.remove('highlight'), 1200);
    }

    function bindEvents() {
        el.refreshBtn.addEventListener('click', () => refreshAll(true));
        el.addFundsForm.addEventListener('submit', handleAddFunds);
        el.transferForm.addEventListener('submit', handleTransferSubmit);

        el.modalCloseBtn.addEventListener('click', closeConfirmModal);
        el.cancelTransferBtn.addEventListener('click', closeConfirmModal);
        el.confirmTransferBtn.addEventListener('click', executeConfirmedTransfer);
        el.confirmModal.addEventListener('click', (event) => {
            if (event.target === el.confirmModal) closeConfirmModal();
        });

        document.addEventListener('keydown', (event) => {
            if (event.key === 'Escape' && !el.confirmModal.classList.contains('hidden')) {
                closeConfirmModal();
            }
        });

        el.jumpAddFunds.addEventListener('click', () => {
            pulseCard(el.addFundsCard);
            el.addAmount.focus();
        });

        el.jumpTransfer.addEventListener('click', () => {
            pulseCard(el.transferCard);
            el.receiverSelect.focus();
        });

        document.querySelectorAll('.chip-btn').forEach((chip) => {
            chip.addEventListener('click', () => {
                const input = document.getElementById(chip.dataset.target);
                if (input) {
                    input.value = chip.dataset.value;
                    input.focus();
                }
            });
        });

        [el.scopeWalletBtn, el.scopeAllBtn].forEach((btn) => {
            btn.addEventListener('click', async () => {
                if (state.scope === btn.dataset.scope) return;
                state.scope = btn.dataset.scope;
                el.scopeWalletBtn.classList.toggle('active', state.scope === 'wallet');
                el.scopeAllBtn.classList.toggle('active', state.scope === 'all');
                try {
                    await loadTransactions();
                } catch (err) {
                    showToast(err.message, true);
                }
            });
        });

        document.querySelectorAll('.filter-pill').forEach((pill) => {
            pill.addEventListener('click', () => {
                state.typeFilter = pill.dataset.type;
                document.querySelectorAll('.filter-pill').forEach((p) => {
                    p.classList.toggle('active', p === pill);
                });
                renderTransactions();
            });
        });
    }

    bindEvents();
    refreshAll(false);
})();
