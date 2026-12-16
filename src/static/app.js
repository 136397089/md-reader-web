let currentPath = '';
        let sidebarVisible = true;
        let openTabs = []; // Array of { path, name }
        let activeTabPath = null;
        let isEditing = false;
        let tocObserver = null;
        let tocCollapsed = localStorage.getItem('tocCollapsed') === 'true';
        const compactLayout = window.matchMedia('(max-width: 1024px)');
        let openDrawer = null;
        let mermaidLoader;
        let mermaidId = 0;
        
        // Icons
        const ICONS = {
            folder: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path d="M19.5 21a3 3 0 003-3v-4.5a3 3 0 00-3-3h-15a3 3 0 00-3 3V18a3 3 0 003 3h15zM1.5 10.146V6a3 3 0 013-3h5.379a2.25 2.25 0 011.59.659l2.122 2.121c.14.141.331.22.53.22H19.5a3 3 0 013 3v1.146A4.483 4.483 0 0019.5 9h-15a4.483 4.483 0 00-3 1.146z" />
</svg>`,
            markdown: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path fill-rule="evenodd" d="M5.625 1.5H9a3.75 3.75 0 013.75 3.75v1.875c0 1.036.84 1.875 1.875 1.875H16.5a3.75 3.75 0 013.75 3.75v7.875c0 1.035-.84 1.875-1.875 1.875H5.625a1.875 1.875 0 01-1.875-1.875V3.375c0-1.036.84-1.875 1.875-1.875zM12.75 12a.75.75 0 00-1.5 0V15H7.875a.75.75 0 000 1.5H11.25v3a.75.75 0 001.5 0v-3h3.375a.75.75 0 000-1.5H12.75v-3z" clip-rule="evenodd" />
  <path d="M14.25 5.25a5.23 5.23 0 00-1.279-3.434 9.768 9.768 0 016.963 6.963A5.23 5.23 0 0016.5 7.5h-1.875a.375.375 0 01-.375-.375V5.25z" />
</svg>`,
            file: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path fill-rule="evenodd" d="M5.625 1.5H9a3.75 3.75 0 013.75 3.75v1.875c0 1.036.84 1.875 1.875 1.875H16.5a3.75 3.75 0 013.75 3.75v7.875c0 1.035-.84 1.875-1.875 1.875H5.625a1.875 1.875 0 01-1.875-1.875V3.375c0-1.036.84-1.875 1.875-1.875zM12.75 12a.75.75 0 00-1.5 0V15H7.875a.75.75 0 000 1.5H11.25v3a.75.75 0 001.5 0v-3h3.375a.75.75 0 000-1.5H12.75v-3z" clip-rule="evenodd" />
  <path d="M14.25 5.25a5.23 5.23 0 00-1.279-3.434 9.768 9.768 0 016.963 6.963A5.23 5.23 0 0016.5 7.5h-1.875a.375.375 0 01-.375-.375V5.25z" />
</svg>`,
            arrowLeft: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path fill-rule="evenodd" d="M7.72 12.53a.75.75 0 010-1.06l7.5-7.5a.75.75 0 111.06 1.06L9.31 12l6.97 6.97a.75.75 0 11-1.06 1.06l-7.5-7.5z" clip-rule="evenodd" />
</svg>`,
            arrowRight: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path fill-rule="evenodd" d="M16.28 11.47a.75.75 0 010 1.06l-7.5 7.5a.75.75 0 01-1.06-1.06L14.69 12 7.72 5.03a.75.75 0 011.06-1.06l7.5 7.5z" clip-rule="evenodd" />
</svg>`,
            close: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 100%; height: 100%;">
  <path fill-rule="evenodd" d="M5.47 5.47a.75.75 0 011.06 0L12 10.94l5.47-5.47a.75.75 0 111.06 1.06L13.06 12l5.47 5.47a.75.75 0 11-1.06 1.06L12 13.06l-5.47 5.47a.75.75 0 01-1.06-1.06L10.94 12 5.47 6.53a.75.75 0 010-1.06z" clip-rule="evenodd" />
</svg>`
        };

        function initThemePicker() {
            const themeSelect = document.getElementById('themeSelect');
            themeSelect.value = themePreference;
            themeSelect.addEventListener('change', () => {
                themePreference = themeSelect.value;
                applyTheme();
                localStorage.setItem('theme', themePreference);
            });
            systemColorScheme.addEventListener('change', applyTheme);
        }

        // 页面加载时获取文件列表
        // 用 DOMContentLoaded 而非 onload：不必等 Google Fonts/MathJax 等资源
        // 加载完成即可发起文件列表请求，显著缩短首屏可见时间
        document.addEventListener('DOMContentLoaded', function () {
            initThemePicker();
            setDrawer(null);
            compactLayout.addEventListener('change', () => {
                setDrawer(null);
                setHeaderMenu(false);
            });
            document.getElementById('drawerBackdrop').addEventListener('click', closeDrawer);
            const menuButton = document.getElementById('headerMenuBtn');
            menuButton.addEventListener('click', () => {
                setHeaderMenu(menuButton.getAttribute('aria-expanded') === 'false');
            });
            document.addEventListener('click', event => {
                if (!event.target.closest('.header-menu')) setHeaderMenu(false);
            });
            loadFileList('');
        });

        // 退出登录
        function logout() {
            if (confirm(TRANSLATIONS['confirm_logout'])) {
                fetch('/api/logout', { method: 'POST' })
                    .then(() => {
                        window.location.href = '/login';
                    });
            }
        }

        // 切换侧边栏显示/隐藏
        function toggleSidebar() {
            if (compactLayout.matches) {
                setDrawer(openDrawer === 'files' ? null : 'files');
                return;
            }

            sidebarVisible = !sidebarVisible;
            updateSidebar();
        }

        function updateSidebar() {
            const sidebar = document.getElementById('sidebar');
            const filesButton = document.getElementById('filesBtn');
            const toggleIcon = document.getElementById('toggleIcon');
            const expanded = compactLayout.matches ? openDrawer === 'files' : sidebarVisible;

            sidebar.classList.toggle('hidden', !sidebarVisible);
            sidebar.inert = !expanded;
            filesButton.setAttribute('aria-expanded', expanded);
            toggleIcon.innerHTML = expanded ? ICONS.arrowLeft : ICONS.arrowRight;
        }

        function setDrawer(drawer, restoreFocus = true) {
            const previousDrawer = openDrawer;
            openDrawer = drawer;
            const app = document.querySelector('.app-container');
            const header = document.getElementById('readerHeader');
            const headerToggle = document.getElementById('toggleHeaderBtn');
            const sidebar = document.getElementById('sidebar');
            const toc = document.getElementById('tocPanel');

            app.dataset.drawer = drawer || '';
            header.inert = Boolean(drawer) || app.classList.contains('header-hidden');
            headerToggle.inert = Boolean(drawer);
            getContentScrollContainer().inert = Boolean(drawer);

            for (const [panel, isOpen] of [[sidebar, drawer === 'files'], [toc, drawer === 'outline']]) {
                if (isOpen) {
                    panel.setAttribute('role', 'dialog');
                    panel.setAttribute('aria-modal', 'true');
                } else {
                    panel.removeAttribute('role');
                    panel.removeAttribute('aria-modal');
                }
            }

            updateSidebar();
            updateTOCPanel();

            if (drawer) {
                const closeButton = drawer === 'files'
                    ? sidebar.querySelector('.drawer-close')
                    : toc.querySelector('.toc-toggle-btn');
                closeButton.focus();
            } else if (previousDrawer && restoreFocus) {
                const opener = document.getElementById(previousDrawer === 'files' ? 'filesBtn' : 'tocBtn');
                const focusTarget = header.inert
                    ? headerToggle
                    : (opener.disabled ? document.getElementById('filesBtn') : opener);
                focusTarget.focus();
            }
        }

        function closeDrawer() {
            setDrawer(null);
        }

        function setHeaderMenu(expanded) {
            document.getElementById('headerMenuBtn').setAttribute('aria-expanded', expanded);
        }

        // 加载文件列表
        function loadFileList(path) {
            fetch(`/api/files?path=${encodeURIComponent(path)}`)
                .then(response => response.json())
                .then(data => {
                    if (data.error) {
                        document.getElementById('fileList').innerHTML =
                            `<li class="error">${TRANSLATIONS['load_error']}${data.error}</li>`;
                        return;
                    }

                    currentPath = data.current_path;
                    document.getElementById('currentPath').textContent =
                        `${TRANSLATIONS['current_path']}${currentPath || '/'}`;

                    const backButton = document.getElementById('backButton');
                    if (currentPath) {
                        backButton.style.display = 'inline-flex';
                        backButton.innerHTML = `${ICONS.arrowLeft} ${TRANSLATIONS['back_to_parent']}`;
                    } else {
                        backButton.style.display = 'none';
                    }

                    const fileList = document.getElementById('fileList');
                    fileList.innerHTML = '';

                    data.items.forEach(item => {
                        const li = document.createElement('li');
                        const browsable = item.type === 'folder' || item.type === 'markdown';
                        const row = document.createElement(browsable ? 'button' : 'div');
                        row.className = `file-item ${item.type}`;
                        row.dataset.path = item.path;
                        row.innerHTML = ICONS[item.type] || ICONS.file;
                        const label = document.createElement('span');
                        label.textContent = item.name;
                        row.appendChild(label);
                        if (browsable) row.type = 'button';

                        if (item.type === 'folder') {
                            row.onclick = () => loadFileList(item.path);
                        } else if (item.type === 'markdown') {
                            row.classList.toggle('active', item.path === activeTabPath);
                            row.onclick = () => {
                                openFile(item.path, item.name);
                                if (openDrawer === 'files') {
                                    setDrawer(null, false);
                                    getContentScrollContainer().focus({ preventScroll: true });
                                }
                            };
                        } else {
                            row.style.color = 'var(--text-light)';
                        }

                        li.appendChild(row);
                        fileList.appendChild(li);
                    });
                })
                .catch(error => {
                    console.error('Error:', error);
                    document.getElementById('fileList').innerHTML =
                        `<li class="error">${TRANSLATIONS['load_file_list_error']}<br><small style="font-size:0.8em;opacity:0.8">${error}</small></li>`;
                });
        }

        // 返回上级目录
        function goBack() {
            const parentPath = currentPath.split('/').slice(0, -1).join('/');
            loadFileList(parentPath);
        }

        // Tab Management
        function openFile(path, name) {
            const existingTab = openTabs.find(t => t.path === path);
            
            if (existingTab) {
                switchTab(path);
            } else {
                // Create new tab
                const tab = { path, name };
                openTabs.push(tab);
                createTabElement(tab);
                createContentElement(tab);
                switchTab(path);
                getContentScrollContainer().scrollTo({ top: 0, behavior: 'instant' });
                loadMarkdownFile(path, document.getElementById(`tab-content-${CSS.escape(path)}`));
            }
        }

        function createTabElement(tab) {
            const tabBar = document.getElementById('tabBar');
            const tabEl = document.createElement('div');
            tabEl.className = 'tab';
            tabEl.id = `tab-${CSS.escape(tab.path)}`;
            tabEl.innerHTML = `
                <button type="button" class="tab-select">
                    <span class="tab-icon" aria-hidden="true">${ICONS.markdown}</span>
                    <span class="tab-title"></span>
                </button>
                <button type="button" class="tab-close">${ICONS.close}</button>
            `;
            const title = tabEl.querySelector('.tab-title');
            title.textContent = tab.name;
            title.title = tab.path;
            tabEl.querySelector('.tab-select').onclick = () => switchTab(tab.path);
            const close = tabEl.querySelector('.tab-close');
            close.setAttribute('aria-label', `${TRANSLATIONS['close']} ${tab.name}`);
            close.onclick = () => closeTab(tab.path);
            
            tabBar.appendChild(tabEl);
        }

        function createContentElement(tab) {
            const wrapper = document.getElementById('markdownWrapper');
            const contentEl = document.createElement('div');
            contentEl.className = 'tab-content';
            contentEl.id = `tab-content-${CSS.escape(tab.path)}`;
            wrapper.appendChild(contentEl);
        }

        function switchTab(path) {
            activeTabPath = path;

            // Update tabs UI
            document.querySelectorAll('.tab').forEach(t => t.classList.remove('active'));
            const activeTab = document.getElementById(`tab-${CSS.escape(path)}`);
            if (activeTab) {
                activeTab.classList.add('active');
                activeTab.scrollIntoView({ block: 'nearest', inline: 'nearest' });
            }

            // Update content visibility
            document.querySelectorAll('.tab-content').forEach(c => c.classList.remove('active'));
            const activeContent = document.getElementById(`tab-content-${CSS.escape(path)}`);
            if (activeContent) activeContent.classList.add('active');
            
            // Hide welcome message if a tab is open
            const welcomeTab = document.getElementById('welcome-tab');
            if (welcomeTab) {
                if (path) {
                    welcomeTab.classList.remove('active');
                } else {
                    welcomeTab.classList.add('active');
                }
            }

            // Update sidebar active state
            document.querySelectorAll('.file-item').forEach(el => el.classList.remove('active'));
            // Use CSS.escape for the selector because path might contain special chars
            // But CSS.escape escapes everything, so we need to be careful with quotes
            // Easier to iterate or use a simpler selector if possible.
            // Actually, querySelector with attribute value requires escaping quotes.
            // Let's just iterate to be safe and avoid complex escaping issues for now, 
            // or use the specific data attribute.
            const fileItems = document.querySelectorAll('.file-item.markdown');
            fileItems.forEach(item => {
                if (item.dataset.path === path) {
                    item.classList.add('active');
                }
            });
            
            isEditing = Boolean(activeContent?.querySelector('.editor-container.active'));
            updateEditButtonState();

            // 更新大纲为当前 Tab
            updateTOCForActiveTab();
        }

        function closeTab(path) {
            const index = openTabs.findIndex(t => t.path === path);
            if (index === -1) return;

            // Remove from array
            openTabs.splice(index, 1);

            // Remove DOM elements
            document.getElementById(`tab-${CSS.escape(path)}`).remove();
            document.getElementById(`tab-content-${CSS.escape(path)}`).remove();

            // Switch to another tab if closing active tab
            if (activeTabPath === path) {
                if (openTabs.length > 0) {
                    // Switch to the last opened tab or the one before/after
                    // Let's switch to the last one for simplicity, or the one at same index
                    const nextTab = openTabs[Math.min(index, openTabs.length - 1)];
                    switchTab(nextTab.path);
                } else {
                    switchTab(null);
                }
            }
        }

        // 加载Markdown文件
        function loadMarkdownFile(filePath, container) {
            if (!container) return;
            
            container.innerHTML =
                `<div class="loading">${TRANSLATIONS['loading']}</div>`;

            fetch(`/api/markdown?file=${encodeURIComponent(filePath)}`)
                .then(response => response.json())
                .then(data => {
                    if (data.error) {
                        container.innerHTML =
                            `<div class="error">${TRANSLATIONS['load_error']}${data.error}</div>`;
                        return;
                    }

                    container.innerHTML = `
                        <div class="markdown-content" id="view-${CSS.escape(filePath)}">${data.html}</div>
                        <div class="editor-container" id="editor-${CSS.escape(filePath)}">
                            <textarea class="markdown-editor" spellcheck="false"></textarea>
                        </div>
                    `;
                    
                    // Set editor content
                    const textarea = container.querySelector('.markdown-editor');
                    if(textarea) {
                        textarea.value = data.raw_content || '';
                        // Auto resize on input - REMOVED for fixed height scrollable editor
                        // textarea.addEventListener('input', function() {
                        //     this.style.height = 'auto';
                        //     this.style.height = (this.scrollHeight) + 'px';
                        // });
                    }
                    
                    // Update button state
                    if (activeTabPath === filePath) {
                        updateEditButtonState();
                    }

                    // 处理列表项样式
                    processListItems(container);
                    wrapMarkdownTables(container);

                    // 重新渲染MathJax
                    renderMath(container);
                    renderMermaid(container);

                    // 处理图片加载错误
                    setupImageHandlers(container);

                    // 生成文档大纲（TOC）
                    if (activeTabPath === filePath) {
                        updateTOCForActiveTab();
                    }
                })
                .catch(error => {
                    console.error('Error:', error);
                    container.innerHTML =
                        `<div class="error">${TRANSLATIONS['load_markdown_error']}</div>`;
                });
        }

        function wrapMarkdownTables(container) {
            container.querySelectorAll('.markdown-content table').forEach(table => {
                const wrapper = document.createElement('div');
                wrapper.className = 'table-scroll';
                table.before(wrapper);
                wrapper.appendChild(table);
            });
        }

        function renderMath(container) {
            const typeset = () => {
                if (!container.isConnected) return;
                window.MathJax?.startup?.promise
                    .then(() => MathJax.typesetPromise([container]))
                    .then(() => addMathStyles(container))
                    .catch(error => console.log(TRANSLATIONS['mathjax_error'], error));
            };

            if (window.MathJax?.startup?.promise) {
                typeset();
            } else {
                document.getElementById('MathJax-script').addEventListener('load', typeset, { once: true });
            }
        }

        function loadMermaid() {
            if (!mermaidLoader) {
                mermaidLoader = new Promise((resolve, reject) => {
                    const script = document.createElement('script');
                    script.src = '/static/mermaid/12.4.1/mermaid.tiny.js';
                    script.onload = () => resolve(window.mermaid);
                    script.onerror = () => {
                        script.remove();
                        reject(new Error('Could not load Mermaid'));
                    };
                    document.head.appendChild(script);
                }).then(mermaid => {
                    mermaid.initialize({
                        startOnLoad: false,
                        securityLevel: 'strict',
                        suppressErrorRendering: true,
                        theme: 'neutral',
                        flowchart: { useMaxWidth: false },
                    });
                    return mermaid;
                }).catch(error => {
                    mermaidLoader = undefined;
                    throw error;
                });
            }
            return mermaidLoader;
        }

        function renderMermaid(container) {
            const blocks = container.querySelectorAll('pre > code.language-mermaid');
            if (!blocks.length) return;
            const renderer = loadMermaid();

            blocks.forEach(async code => {
                try {
                    const mermaid = await renderer;
                    if (!code.isConnected) return;

                    const { svg } = await mermaid.render(`reader-mermaid-${++mermaidId}`, code.textContent);
                    if (!code.isConnected) return;

                    const diagram = document.createElement('div');
                    diagram.className = 'mermaid-diagram';
                    diagram.innerHTML = svg;
                    code.parentElement.replaceWith(diagram);
                } catch (error) {
                    if (!code.isConnected) return;
                    const message = document.createElement('p');
                    message.className = 'mermaid-error';
                    message.textContent = TRANSLATIONS['mermaid_error'];
                    code.parentElement.before(message);
                    console.warn(TRANSLATIONS['mermaid_error'], error);
                }
            });
        }
        
        function setupImageHandlers(container) {
            const images = container.querySelectorAll('img');
            images.forEach(img => {
                img.onerror = function () {
                    this.style.border = '2px dashed #dc3545';
                    this.style.padding = '10px';
                    this.style.backgroundColor = '#f8d7da';
                    this.style.color = '#721c24';
                    this.title = TRANSLATIONS['image_load_error'] + this.src;
                };

                // 添加图片点击放大功能
                img.onclick = function () {
                    if (this.style.transform === 'scale(2)') {
                        this.style.transform = 'scale(1)';
                        this.style.cursor = 'zoom-in';
                        this.style.position = 'relative';
                        this.style.zIndex = '1';
                    } else {
                        this.style.transform = 'scale(2)';
                        this.style.cursor = 'zoom-out';
                        this.style.position = 'relative';
                        this.style.zIndex = '1000';
                    }
                };
            });
        }

        // 为数学公式添加样式类
        function addMathStyles(container) {
            const root = container || document;
            // 为行内数学公式添加样式
            const inlineMath = root.querySelectorAll('mjx-container[jax="CHTML"]:not([display="true"])');
            inlineMath.forEach(el => {
                if (!el.classList.contains('math-inline')) {
                    el.classList.add('math-inline');
                }
            });

            // 为块级数学公式添加样式
            const displayMath = root.querySelectorAll('mjx-container[jax="CHTML"][display="true"]');
            displayMath.forEach(el => {
                if (!el.parentElement.classList.contains('math-display')) {
                    const wrapper = document.createElement('div');
                    wrapper.classList.add('math-display');
                    el.parentNode.insertBefore(wrapper, el);
                    wrapper.appendChild(el);
                }
            });
        }

        // 处理列表项样式
        function processListItems(container) {
            const root = container || document;
            const content = root.querySelector('.markdown-content');
            if (!content) return;

            // 处理段落中的列表项
            const paragraphs = content.querySelectorAll('p');
            paragraphs.forEach(p => {
                const text = p.textContent.trim();
                // 检查是否以"- "或"  - "开头（支持缩进）
                const listMatch = text.match(/^(\s*)- (.+)/);
                if (listMatch) {
                    const indent = listMatch[1].length;
                    const listText = listMatch[2];

                    // 设置样式
                    p.setAttribute('data-list-item', 'true');
                    p.style.marginLeft = `${1.5 + indent * 0.5}em`;
                    p.style.textIndent = '-1.5em';
                    p.style.position = 'relative';

                    // 移除原始的"- "文本
                    p.innerHTML = p.innerHTML.replace(/^(\s*)- /, '');
                }
            });

            // 处理现有的ul li元素，确保嵌套缩进正确
            const lists = content.querySelectorAll('ul');
            lists.forEach(ul => {
                let level = 0;
                let parent = ul.parentElement;
                while (parent && parent !== content) {
                    if (parent.tagName === 'LI') {
                        level++;
                    }
                    parent = parent.parentElement;
                }

                // 根据嵌套级别调整缩进
                if (level > 0) {
                    ul.style.paddingLeft = `${1.5 + level * 0.5}em`;
                }
            });
        }

        function toggleHeader() {
            const appContainer = document.querySelector('.app-container');
            const toggleBtn = document.getElementById('toggleHeaderBtn');
            const hidden = appContainer.classList.toggle('header-hidden');
            const header = document.getElementById('readerHeader');
            header.inert = hidden || Boolean(openDrawer);
            toggleBtn.textContent = TRANSLATIONS[hidden ? 'show_header' : 'hide_header'];
            toggleBtn.setAttribute('aria-expanded', !hidden);
            setHeaderMenu(false);

            if (compactLayout.matches && !openDrawer) {
                (hidden ? toggleBtn : document.getElementById('filesBtn')).focus();
            }
        }

        // 添加键盘快捷键
        document.addEventListener('keydown', function (e) {
            if (e.key === 'Escape') {
                if (openDrawer) {
                    closeDrawer();
                } else {
                    const menuButton = document.getElementById('headerMenuBtn');
                    if (menuButton.getAttribute('aria-expanded') === 'true') {
                        setHeaderMenu(false);
                        menuButton.focus();
                    }
                }
                return;
            }

            // 原有的快捷键代码保持不变
            if ((e.ctrlKey || e.metaKey) && e.key === 'b') {
                e.preventDefault();
                toggleSidebar();
            }

            // 添加新的快捷键: Ctrl/Cmd + H 切换标题栏
            if ((e.ctrlKey || e.metaKey) && e.key === 'h') {
                e.preventDefault();
                toggleHeader();
            }
            
            // Save shortcut
            if ((e.ctrlKey || e.metaKey) && e.key === 's') {
                e.preventDefault();
                if (isEditing) {
                    saveFile();
                }
            }
        });

        function toggleEditMode() {
            if (!activeTabPath) return;
            
            const container = document.getElementById(`tab-content-${CSS.escape(activeTabPath)}`);
            if (!container) return;
            
            const viewEl = container.querySelector('.markdown-content');
            const editorEl = container.querySelector('.editor-container');
            const textarea = editorEl.querySelector('textarea');
            
            if (!isEditing) {
                // Switch to Edit Mode
                isEditing = true;
                viewEl.style.display = 'none';
                editorEl.classList.add('active');
                
                // Auto resize when entering edit mode - REMOVED
                // textarea.style.height = 'auto';
                // textarea.style.height = (textarea.scrollHeight) + 'px';
                
                textarea.focus();
                updateEditButtonState();
                updateTOCForActiveTab();
            } else {
                // Switch to Preview Mode (View Mode)
                const content = textarea.value;
                
                viewEl.innerHTML = `<div class="loading">${TRANSLATIONS['loading']}</div>`;
                viewEl.style.display = 'block';
                editorEl.classList.remove('active');
                
                fetch('/api/preview', {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/json'
                    },
                    body: JSON.stringify({
                        content: content,
                        file_path: activeTabPath
                    })
                })
                .then(response => response.json())
                .then(data => {
                    if (data.error) {
                        viewEl.innerHTML = `<div class="error">${data.error}</div>`;
                    } else {
                        viewEl.innerHTML = data.html;
                        processListItems(container);
                        wrapMarkdownTables(container);
                        renderMath(viewEl);
                        renderMermaid(viewEl);
                        setupImageHandlers(viewEl);
                        updateTOCForActiveTab();
                    }
                })
                .catch(err => {
                    viewEl.innerHTML = `<div class="error">${err}</div>`;
                });
                
                isEditing = false;
                updateEditButtonState();
            }
        }
        
        function saveFile() {
            if (!activeTabPath) return;
            
            const container = document.getElementById(`tab-content-${CSS.escape(activeTabPath)}`);
            if (!container) return;
            
            const textarea = container.querySelector('textarea');
            const content = textarea.value;
            
            fetch('/api/save', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/json'
                },
                body: JSON.stringify({
                    file: activeTabPath,
                    content: content
                })
            })
            .then(response => response.json())
            .then(data => {
                if (data.success) {
                    alert(TRANSLATIONS['save_success']);
                } else {
                    alert(TRANSLATIONS['save_error'] + data.error);
                }
            })
            .catch(err => {
                alert(TRANSLATIONS['save_error'] + err);
            });
        }
        
        function updateEditButtonState() {
            const editBtn = document.getElementById('editBtn');
            const saveBtn = document.getElementById('saveBtn');
            
            const activeContent = activeTabPath && document.getElementById(`tab-content-${CSS.escape(activeTabPath)}`);
            if (!activeContent?.querySelector('.markdown-editor')) {
                editBtn.style.display = 'none';
                saveBtn.style.display = 'none';
                return;
            }
            
            if (isEditing) {
                editBtn.style.display = 'flex';
                editBtn.innerHTML = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
  <path d="M12 15a3 3 0 100-6 3 3 0 000 6z" />
  <path fill-rule="evenodd" d="M1.323 11.447C2.811 6.976 7.028 3.75 12.001 3.75c4.97 0 9.185 3.223 10.675 7.69.12.362.12.752 0 1.113-1.487 4.471-5.705 7.697-10.677 7.697-4.97 0-9.186-3.223-10.675-7.69a1.762 1.762 0 010-1.113zM17.25 12a5.25 5.25 0 11-10.5 0 5.25 5.25 0 0110.5 0z" clip-rule="evenodd" />
</svg>`;
                editBtn.title = TRANSLATIONS['preview'];
                saveBtn.style.display = 'flex';
            } else {
                editBtn.style.display = 'flex';
                editBtn.innerHTML = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="currentColor" style="width: 1.25rem; height: 1.25rem;">
                              <path d="M21.731 2.269a2.625 2.625 0 00-3.712 0l-1.157 1.157 3.712 3.712 1.157-1.157a2.625 2.625 0 000-3.712zM19.513 8.199l-3.712-3.712-12.15 12.15a5.25 5.25 0 00-1.32 2.214l-.8 2.685a.75.75 0 00.933.933l2.685-.8a5.25 5.25 0 002.214-1.32L19.513 8.2z" />
                            </svg>`;
                editBtn.title = TRANSLATIONS['edit'];
                saveBtn.style.display = 'none';
            }
        }


        // =========================================================
        // Table of Contents (TOC / 文档大纲)
        // =========================================================

        function getContentScrollContainer() {
            return document.querySelector('.content');
        }

        function getActiveMarkdownContainer() {
            if (!activeTabPath || isEditing) return null;
            const activeContent = document.getElementById(`tab-content-${CSS.escape(activeTabPath)}`);
            return activeContent ? activeContent.querySelector('.markdown-content') : null;
        }

        function generateHeadingId(heading, index) {
            if (heading.id) return heading.id;
            const slug = (heading.textContent || '')
                .trim()
                .toLowerCase()
                .replace(/[^\w\u4e00-\u9fa5]+/g, '-')
                .replace(/^-+|-+$/g, '') || `heading-${index}`;
            return `${slug}-${index}`;
        }

        function updateTOCForActiveTab() {
            const tocPanel = document.getElementById('tocPanel');
            const tocContent = document.getElementById('tocContent');
            const contentEl = getActiveMarkdownContainer();

            if (!tocPanel || !tocContent) return;

            // 先清理旧观察器，避免交叉 Tab 泄漏
            if (tocObserver) {
                tocObserver.disconnect();
                tocObserver = null;
            }

            const headings = contentEl ? Array.from(contentEl.querySelectorAll('h1, h2, h3, h4, h5, h6')) : [];

            if (headings.length === 0) {
                tocContent.innerHTML = '';
                tocPanel.classList.add('hidden');
                updateTOCPanel();
                if (openDrawer === 'outline') closeDrawer();
                return;
            }

            const list = document.createElement('ul');
            list.className = 'toc-list';

            headings.forEach((heading, index) => {
                const level = parseInt(heading.tagName.charAt(1), 10);
                if (!heading.id) {
                    heading.id = generateHeadingId(heading, index);
                }

                const li = document.createElement('li');
                const link = document.createElement('a');
                link.className = `toc-item level-${level}`;
                link.textContent = heading.textContent.trim();
                link.dataset.target = heading.id;
                link.href = `#${heading.id}`;
                link.onclick = (e) => {
                    e.preventDefault();
                    scrollToHeading(heading.id);
                };

                li.appendChild(link);
                list.appendChild(li);
            });

            tocContent.innerHTML = '';
            tocContent.appendChild(list);

            tocPanel.classList.remove('hidden');
            updateTOCPanel();

            observeTOC(headings);
            syncTOCActive();
        }

        function scrollToHeading(headingId) {
            const contentEl = getActiveMarkdownContainer();
            if (!contentEl || !headingId) return;
            const heading = contentEl.querySelector(`#${CSS.escape(headingId)}`);
            if (!heading) return;

            if (openDrawer === 'outline') {
                setDrawer(null, false);
                getContentScrollContainer().focus({ preventScroll: true });
            }
            heading.scrollIntoView({ block: 'start' });
            setActiveTOCItem(headingId);
        }

        function observeTOC(headings) {
            const content = getContentScrollContainer();
            if (!content || headings.length === 0) return;

            tocObserver = new IntersectionObserver((entries) => {
                const visible = entries
                    .filter(e => e.isIntersecting)
                    .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);

                if (visible.length > 0) {
                    setActiveTOCItem(visible[0].target.id);
                }
            }, {
                root: content,
                rootMargin: '-80px 0px -60% 0px',
                threshold: [0, 0.25, 0.5, 0.75, 1]
            });

            headings.forEach(h => tocObserver.observe(h));
        }

        function setActiveTOCItem(headingId) {
            document.querySelectorAll('.toc-item').forEach(item => item.classList.remove('active'));
            if (!headingId) return;

            const item = document.querySelector(`.toc-item[data-target="${CSS.escape(headingId)}"]`);
            if (item) {
                item.classList.add('active');
                if (!compactLayout.matches || openDrawer === 'outline') {
                    item.scrollIntoView({ block: 'nearest' });
                }
            }
        }

        function syncTOCActive() {
            const content = getContentScrollContainer();
            const contentEl = getActiveMarkdownContainer();
            if (!content || !contentEl) return;

            const contentRect = content.getBoundingClientRect();
            const offset = contentRect.top + 100;
            const headings = Array.from(contentEl.querySelectorAll('h1, h2, h3, h4, h5, h6'));

            let current = null;
            headings.forEach(heading => {
                const rect = heading.getBoundingClientRect();
                if (rect.top <= offset) {
                    current = heading;
                }
            });

            if (current) {
                setActiveTOCItem(current.id);
            }
        }

        function updateTOCPanel() {
            const panel = document.getElementById('tocPanel');
            const button = document.getElementById('tocBtn');
            const available = !panel.classList.contains('hidden');
            const expanded = available && (compactLayout.matches ? openDrawer === 'outline' : !tocCollapsed);
            panel.classList.toggle('collapsed', available && !compactLayout.matches && tocCollapsed);
            panel.inert = !available || (compactLayout.matches && !expanded);
            button.disabled = !available;
            button.setAttribute('aria-expanded', expanded);
        }

        function toggleTOC() {
            const panel = document.getElementById('tocPanel');
            if (!panel || panel.classList.contains('hidden')) return;

            if (compactLayout.matches) {
                setDrawer(openDrawer === 'outline' ? null : 'outline');
                if (openDrawer === 'outline') {
                    panel.querySelector('.toc-item.active')?.scrollIntoView({ block: 'nearest' });
                }
                return;
            }

            tocCollapsed = !tocCollapsed;
            localStorage.setItem('tocCollapsed', tocCollapsed);
            updateTOCPanel();
        }
