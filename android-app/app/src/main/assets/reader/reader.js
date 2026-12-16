window.MathJax = {
    tex: {
        inlineMath: [['$', '$'], ['\\(', '\\)']],
        displayMath: [['$$', '$$'], ['\\[', '\\]']],
        processEscapes: true,
        tags: 'ams',
        macros: {
            RR: '\\mathbb{R}', NN: '\\mathbb{N}', QQ: '\\mathbb{Q}', ZZ: '\\mathbb{Z}',
            CC: '\\mathbb{C}', dd: '\\mathrm{d}', ee: '\\mathrm{e}', ii: '\\mathrm{i}',
            jj: '\\mathrm{j}', kk: '\\mathrm{k}', Re: '\\mathrm{Re}', Im: '\\mathrm{Im}',
            rank: '\\mathrm{rank}', tr: '\\mathrm{tr}', diag: '\\mathrm{diag}', det: '\\mathrm{det}',
            lim: '\\mathrm{lim}', sup: '\\mathrm{sup}', inf: '\\mathrm{inf}',
            limsup: '\\mathrm{limsup}', liminf: '\\mathrm{liminf}',
        },
    },
    chtml: { fontURL: '/assets/reader/vendor/mathjax/3.2.2/fonts' },
    options: { enableMenu: false },
};

async function renderDiagrams() {
    const blocks = document.querySelectorAll('pre > code.language-mermaid');
    if (!blocks.length) return;
    try {
        await new Promise((resolve, reject) => {
            const script = document.createElement('script');
            script.src = '/assets/reader/vendor/mermaid/12.4.1/mermaid.tiny.js';
            script.onload = resolve;
            script.onerror = reject;
            document.head.append(script);
        });
        const engine = window.mermaid;
        engine.initialize({
            startOnLoad: false,
            securityLevel: 'strict',
            suppressErrorRendering: true,
            theme: 'neutral',
            flowchart: { useMaxWidth: false },
        });
        for (const [index, code] of Array.from(blocks).entries()) {
            try {
                const { svg } = await engine.render('document-diagram-' + index, code.textContent);
                const diagram = document.createElement('div');
                diagram.className = 'mermaid';
                diagram.innerHTML = svg;
                code.parentElement.replaceWith(diagram);
            } catch {
                showDiagramError(code.parentElement);
            }
        }
    } catch {
        for (const code of blocks) showDiagramError(code.parentElement);
    }
}

function showDiagramError(block) {
    const notice = document.createElement('p');
    notice.className = 'render-error';
    notice.textContent = '这张 Mermaid 图表无法渲染。';
    block.before(notice);
}

document.addEventListener('DOMContentLoaded', renderDiagrams);
