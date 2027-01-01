# The steps (robot.py runs them): what a person does, with what has to be true after each one.
add_list("a", "Casa")
add_list("b", "Praia")
time.sleep(6)


def top(): return sh("shell", "dumpsys activity activities | grep mResumed")


def inside(b): return b is not None and b[1] > 100 * H // 720


# Ajustes: each section opens with ▶ and every button in it can be reached.
settings()
sections = []
for _ in range(9):
    t = focused()[0]
    if t in sections: break
    sections.append(t)
    shot("ajustes-" + re.sub(r"\W+", "-", t.lower()))
    key("DPAD_RIGHT")
    seen = []
    for _ in range(14):
        t2, b = focused()
        if t2 in seen: break
        seen.append(t2)
        if b and not (0 <= b[1] and b[3] <= H + 2): check(False, "Ajustes › %s: “%s” is off the screen %s" % (t, t2, b))
        key("DPAD_DOWN", wait=0.25)
    print("        %s: %s" % (t, " → ".join(s[:30] for s in seen)))
    check(len(seen) > 0 and seen[0] != t, "Ajustes › %s: ▶ goes into it" % t)
    check(seen[-1] not in ("Minhas listas", "Modo leve", "Tela inicial") and inside(focused()[1]), "Ajustes › %s: ▼ at the end stays in it (%s)" % (t, focused()[0][:30]))
    for _ in range(8):
        key("DPAD_LEFT", wait=0.2)
        if focused()[0] == t: break
    if not check(focused()[0] == t, "Ajustes › %s: ◀ comes back to the sections" % t): break
    key("DPAD_DOWN")
check("Minhas listas" in sections and "Modo leve" in sections, "Ajustes: all the sections (%s)" % ", ".join(sections))

# Atualizar agora: the selection stays on it from the click to the end of the download.
settings("Minhas listas")
key("DPAD_RIGHT")
t = focused()[0]
check("Atualizar agora" in t, "Minhas listas: “Atualizar agora” is the first button (%s)" % t)
key("DPAD_CENTER", wait=0.2)
lost = []
for _ in range(8):
    t, b = focused()
    if not t or not ("tualiz" in t): lost.append(t)
shot("atualizando")
check(not lost, "Atualizar agora: the selection stays while it downloads (%s)" % lost)

for tab, word in (("Filmes", "filmes"), ("Séries", "séries")):
    goto(tab)
    shot(word)
    reset()
    key("DPAD_DOWN", wait=0.6)
    check(inside(focused()[1]), tab + ": ▼ goes into the categories")
    fast("DPAD_DOWN", 8)
    time.sleep(0.8)
    shot(word + "-categoria")
    fast("DPAD_UP", 8)
    time.sleep(0.6)
    check(inside(focused()[1]), tab + ": holding ▲ stops at the first line")
    check(focused()[0] == "Novidades", tab + ": opens on Novidades (%s)" % focused()[0])
    shot(word + "-novidades")
    key("DPAD_DOWN", wait=0.8)
    check(focused()[0] == "Ação", tab + ": ▼ from the shortcuts goes to the first category (%s)" % focused()[0])
    key("DPAD_RIGHT", wait=0.8)
    first, b = focused()
    shot(word + "-grade")
    check(inside(b) and b[0] > W // 5, tab + ": ▶ goes into the grid (%s)" % first)
    frames(tab + ", getting in")
    reset()
    down = 40 if tab == "Filmes" else 2
    fast("DPAD_DOWN", down)
    time.sleep(1)
    frames(tab + ", %d down" % down)
    far, b = focused()
    time.sleep(1.5)
    shot(word + "-embaixo")
    print("        %s → %s" % (first, far))
    check(inside(b) and far != first, tab + ": going down keeps the place")
    key("DPAD_RIGHT", "DPAD_RIGHT", "DPAD_LEFT")
    near, b = focused()
    check(inside(b) and near != far, tab + ": ▶ and ◀ move by one")
    key("BACK", wait=0.8)
    check(focused()[0] == tab, tab + ": VOLTAR goes up to the pill")
    key("DPAD_DOWN", wait=0.6)
    check(focused()[0] == near, tab + ": ▼ returns to the same title")
    if tab == "Filmes":
        key("DPAD_CENTER", wait=6)
        check("PlayerActivity" in top(), "Filmes: OK opens the player")
        check(moving(), "Player: the film plays")
        shot("player")
        # Another list, from the same point.
        fast("DPAD_RIGHT", 6)
        time.sleep(4)
        sh("shell", "input keyevent --longpress KEYCODE_DPAD_CENTER")
        time.sleep(1.5)
        shot("player-fonte")
        key("DPAD_DOWN", "DPAD_CENTER", wait=1)
        time.sleep(5)
        key("DPAD_UP", wait=0.6)
        shot("player-outra-fonte")
        check(moving(), "Player: plays from the other list")
        key("DPAD_CENTER", wait=1.5)   # paused: the screen can only be read while nothing moves
        shot("player-pausado")
        opened = [l.split("player: open ")[1] for l in sh("logcat", "-d", "-s", "FreeMyTV").splitlines() if "player: open " in l]
        check(len(opened) == 2 and opened[0].split("[")[1][:2] != opened[1].split("[")[1][:2], "Player: the other list is the one playing (%s)" % opened)
        for _ in range(4):
            if "PlayerActivity" in top(): key("BACK", wait=1.2)
        check("MoviesActivity" in top() and focused()[0] == near, "Filmes: VOLTAR from the player returns to the film (%s)" % focused()[0])
        sh("shell", "input keyevent --longpress KEYCODE_DPAD_CENTER")
        time.sleep(1)
        shot("filme-menu")
        key("DPAD_DOWN", "DPAD_CENTER", wait=1)
        time.sleep(1)
        check(focused()[0] == near, "Filmes: favouriting keeps the place (%s)" % focused()[0])
        names()
        key(*["DPAD_UP"] * 3, wait=0.5)   # Novidades, ★ Favoritos, Continuar
        check(focused()[0] == "Continuar", "Filmes: Continuar is the first shortcut (%s)" % focused()[0])
        key("DPAD_RIGHT", wait=1)
        shot("filmes-continuar")
        check(focused()[0] == near, "Continuar: the film left in the middle is there (%s)" % focused()[0])
        names()
        key("DPAD_DOWN", wait=0.5)
        key("DPAD_RIGHT", wait=1)
        check(focused()[0] == near, "★ Favoritos: the favourite is there (%s)" % focused()[0])
        shot("filmes-favoritos")
    if tab == "Séries":
        key("DPAD_CENTER", wait=3)
        shot("serie-episodios")
        fast("DPAD_DOWN", 12)
        time.sleep(0.8)
        check(focused()[0].startswith("13"), "Séries: ▼ goes down the episodes (%s)" % focused()[0])
        key("DPAD_LEFT", "DPAD_DOWN", "DPAD_RIGHT", wait=0.5)
        shot("serie-temporada-2")
        check(focused()[0].startswith("1 "), "Séries: another season opens on its first episode (%s)" % focused()[0])
        check("Temporada" in words(tree()), "Séries: OK opens the episodes")
        key("DPAD_CENTER", wait=6)
        check("PlayerActivity" in top() and moving(), "Séries: the episode plays")
        fast("DPAD_RIGHT", 34)   # 10 s each, of 6 minutes
        time.sleep(3)
        shot("episodio-no-fim")
        time.sleep(28)
        key("DPAD_CENTER", wait=1.5)
        shot("episodio-seguinte")
        opened = [l.split("player: open ")[1] for l in sh("logcat", "-d", "-s", "FreeMyTV").splitlines() if "player: open " in l]
        check(opened[-1].startswith("T2:E2"), "Séries: the next episode comes by itself (%s)" % opened[-2:])
        for _ in range(4):
            if "PlayerActivity" in top(): key("BACK", wait=1.2)
        check(focused()[0].startswith("2 "), "Séries: VOLTAR from the player returns to the episode left in the middle (%s)" % focused()[0])
        shot("serie-depois")
        key("BACK", wait=2)
        check(focused()[0] == near, "Séries: VOLTAR returns to the show (%s)" % focused()[0])
    # Another tab and back: the same place.
    goto("Buscar")
    goto(tab)
    key("DPAD_DOWN", "DPAD_RIGHT", wait=0.8)
    check(focused()[0] == near, tab + ": the place is kept after another tab (%s)" % focused()[0])

goto("Ao vivo")
time.sleep(1)
shot("aovivo")
reset()
key("DPAD_DOWN", wait=0.5)
check(inside(focused()[1]), "Ao vivo: ▼ goes into the groups")
fast("DPAD_DOWN", 3)
time.sleep(0.8)
key("DPAD_RIGHT", wait=1)
a1, b = focused()
check("Canal" in a1, "Ao vivo: ▶ goes into the channels (%s)" % a1)
fast("DPAD_DOWN", 20)
time.sleep(1.2)
frames("Ao vivo, 20 down")
a2, b = focused()
shot("aovivo-embaixo")
check("Canal" in a2 and a2 != a1, "Ao vivo: going down keeps the place (%s → %s)" % (a1, a2))
sh("shell", "input keyevent --longpress KEYCODE_DPAD_CENTER")
time.sleep(1)
shot("aovivo-menu")
check("Assistir" in focused()[0], "Ao vivo: holding OK opens the channel's menu")
key("BACK", wait=0.8)
check(focused()[0] == a2, "Ao vivo: closing the menu returns to the channel")
key("DPAD_CENTER", wait=7)
check("PlayerActivity" in top() and moving(), "Ao vivo: OK plays the channel")
shot("canal")
key("DPAD_RIGHT", wait=6)
shot("canal-seguinte")
check(moving(), "Ao vivo: ▶ plays the next channel")
for _ in range(4):
    if "PlayerActivity" in top(): key("BACK", wait=1.2)
check(focused()[0] == a2, "Ao vivo: VOLTAR from the player returns to the channel (%s)" % focused()[0])

goto("Buscar")
shot("buscar")
key("DPAD_DOWN", wait=0.5)
sh("shell", "input text noite")
time.sleep(3)
key("BACK", wait=1.5)   # the keyboard
shot("buscar-noite")
for _ in range(2): key("DPAD_DOWN", wait=0.5)
shot("buscar-noite-2")
check(inside(focused()[1]), "Buscar: ▼ goes into what was found (%s)" % focused()[0][:50])

goto("Filmes")
key("BACK", wait=2)
shot("volta-inicio")
check("HomeActivity" in top(), "VOLTAR on the pill goes to the home screen")
reset()
for k in ("DPAD_DOWN", "DPAD_RIGHT", "DPAD_LEFT", "DPAD_UP", "DPAD_RIGHT", "DPAD_LEFT"): key(k, wait=0.3)
frames("Início, moving around")
shot("inicio-fim")

# The home screen's pill: OK opens a tab.
key("DPAD_UP", "DPAD_UP", "DPAD_RIGHT", wait=0.5)
shot("inicio-pilula")
key("DPAD_CENTER", wait=2.5)
shot("inicio-abre")
check("MoviesActivity" in top(), "Início: OK on the pill opens the tab")
