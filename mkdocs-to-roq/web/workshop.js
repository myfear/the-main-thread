const menu = document.querySelector("#workshop-menu");
const menuToggle = document.querySelector("#menu-toggle");

if (menu && menuToggle) {
    document.documentElement.classList.add("menu-ready");
    menuToggle.addEventListener("click", () => {
        menuToggle.setAttribute("aria-expanded", String(menuToggle.getAttribute("aria-expanded") !== "true"));
    });
    const current = [...menu.querySelectorAll("a")].find(link => link.pathname === location.pathname);
    if (current) current.setAttribute("aria-current", "page");
}

const shortcut = document.querySelector(".workshop-search kbd");
if (shortcut && /Mac|iPhone|iPad/.test(navigator.platform)) shortcut.textContent = "⌘ K";

for (const heading of document.querySelectorAll(".content-prose :is(h1,h2,h3,h4,h5,h6)[id]")) {
    const link = document.createElement("a");
    link.className = "heading-link";
    link.href = "#" + encodeURIComponent(heading.id);
    link.setAttribute("aria-label", "Link to " + heading.textContent);
    const icon = document.createElement("i");
    icon.className = "fa-solid fa-link";
    icon.setAttribute("aria-hidden", "true");
    link.append(icon);
    heading.append(link);
}

const firstSection = document.querySelector(".content-prose h2[id]");
if (firstSection) {
    const updateOutline = () => {
        document.documentElement.classList.toggle("before-sections", firstSection.getBoundingClientRect().top > 20);
    };
    updateOutline();
    window.addEventListener("scroll", updateOutline, { passive: true });
}

for (const code of document.querySelectorAll(".content-prose pre > code")) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "copy-code";
    button.textContent = "Copy";
    button.setAttribute("aria-label", "Copy code");
    button.addEventListener("click", async () => {
        try {
            await navigator.clipboard.writeText(code.textContent);
            button.textContent = "Copied";
        } catch {
            button.textContent = "Select code to copy";
        }
        setTimeout(() => { button.textContent = "Copy"; }, 2200);
    });
    code.parentElement.append(button);
}
