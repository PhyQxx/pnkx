-- Explicit associations only: never infer inventory identity from a recipe or shopping name.
ALTER TABLE px_recipe_ingredient ADD COLUMN inventory_item_id BIGINT NULL;
ALTER TABLE px_shopping_item ADD COLUMN inventory_item_id BIGINT NULL;
CREATE INDEX idx_shopping_inventory ON px_shopping_item(inventory_item_id,fulfillment_state,del_flag);
