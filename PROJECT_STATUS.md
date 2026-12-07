# FITME project status

Reviewed December 7, 2026. [Build and setup](README.md) · [Executed checks](VERIFICATION.md)

| Feature | Current behavior |
| --- | --- |
| Accounts and profile | Firebase email verification, sign-in, password reset, style, occasion and location settings |
| Wardrobe | Explore uses 48 bundled catalog items. Room stores user-owned outfits, favorites and calendar plans on the device. |
| Weather and styling | Home and scanner use the existing weather feed. The scanner ranks suitable catalog items using weather, style, occasion, reviewed clothing and color. |
| Outfit scanner | CameraX and the system picker feed the bundled YOLOS Fashionpedia model. The preview supports crop and retake. Users can correct, remove or add clothing before viewing the assessment. |
| Builder and Favorites | Add individual items or the recommended look, replace pieces, continue browsing the catalog, and save favorite looks. |
| Shopping and history | Reviewed garments and catalog recommendations can open a Shopee PH search. Saving text analysis and shopping searches is optional. Existing account archives retain their saved product snapshots. |

## Recognition limits

Dress is the only category eligible for automatic acceptance at the validated threshold. Eleven further garment and accessory classes can appear as suggestions to confirm. Subtypes such as jeans, hoodies and sneakers require user input. Poor lighting, overlap, small items and busy backgrounds can leave pieces unrecognized. [Model and measurements](tools/scanner/MODEL.md)

## Operational notes

- New installations need the team's Firebase Android configuration for the normal account flow. Live weather and opening Shopee require connectivity. The installed detector, catalog and ranking can run offline.
- Saved outfit and planner data are device-local. Firestore stores profile information, optional text scan history and shopping favorites. User accounts and existing documents use their original schemas.
- Catalog IDs connect saved looks, artwork and recommendations. The existing seed mechanism inserts missing catalog data when a catalog is incomplete. Editing a seed row alone does not migrate existing entries.
- The ownership or source of the original catalog illustrations was an open question in the December 4 project review. This work reuses the supplied catalog art. The instrumented test photographs have separate, documented origins.
- Physical-device scanner and Shopee handling coverage is tracked in the verification record. Catalog recommendations open keyword searches and the merchant controls its own results.
