# The steps (robot.py runs them): what a person does, with what has to be true after each one.
goto("Ajustes")
add_list("a", "Casa")
goto("Ajustes")
add_list("b", "Praia")
time.sleep(6)

# Ajustes: every button can be reached with the arrows.
goto("Ajustes")
seen = []
for _ in range(40):
    key("DPAD_DOWN", wait=0.15)
    t = focused()[0]
    if t and t not in seen: seen.append(t)
shot("ajustes-fim")
print("        down Ajustes: " + " → ".join(s[:40] for s in seen))
check(any("Atualizar" in s for s in seen), "Ajustes: reaches “Atualizar agora”")

# Filmes: down the long category.
goto("Filmes")
shot("filmes")
reset()
key("DPAD_DOWN", "DPAD_RIGHT", wait=0.6)
shot("filmes-grade")
first = focused()[0]
fast("DPAD_DOWN", 30)
time.sleep(1.5)
frames("Filmes, 30 down")
t, b = focused()
shot("filmes-embaixo")
print("        selected: %s %s" % (t[:60], b))
check(b is not None and b[1] > 130 * H // 720, "Filmes: still in the grid after 30 down")
for _ in range(3): key("DPAD_CENTER", wait=1.5) if "Mostrar mais" in focused()[0] else None
t, b = focused()
check(b is not None and b[1] > 130 * H // 720 and t != first, "Filmes: “Mostrar mais” keeps the place")
shot("filmes-mais")
