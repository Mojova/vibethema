package com.vibethema.model;

import com.vibethema.model.equipment.*;
import com.vibethema.service.EquipmentDataService;

/** Factory for creating and initializing new character data. */
public class CharacterFactory {

    /**
     * Creates a new character with the standard starting traits.
     *
     * @return A newly initialized CharacterData instance.
     */
    public static CharacterData createNewCharacter() {
        CharacterData character = new CharacterData();
        character.setDirty(false);
        return character;
    }

    /** Initializes a new character with default equipment if available. */
    public void initializeDefaultEquipment(
            CharacterData character, EquipmentDataService equipmentService) {
        if (equipmentService != null) {
            Weapon unarmed = equipmentService.loadWeapon(Weapon.UNARMED_ID);
            if (unarmed != null) {
                character.getWeapons().add(unarmed.copy());
            }
        }
    }
}
