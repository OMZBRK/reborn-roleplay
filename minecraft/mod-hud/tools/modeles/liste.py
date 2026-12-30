"""La liste des objets pour le banc de contrôle (REBORN_MODELES_LISTE) : python -X utf8 liste.py > modeles_liste.txt"""
from catalogue import OBJETS

for id_, o in OBJETS.items():
    print(o["famille"], id_)
