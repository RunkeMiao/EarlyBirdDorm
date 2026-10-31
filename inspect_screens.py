from PIL import Image

def sample(path, out):
    im = Image.open(path).convert('RGB')
    w, h = im.size
    with open(out, 'w', encoding='utf-8') as f:
        for y in range(0, h, 20):
            parts = []
            for x in range(0, w, 20):
                r, g, b = im.getpixel((x, y))
                parts.append(f"{r:3d},{g:3d},{b:3d}")
            f.write(f"y={y:4d}: " + " ".join(parts) + "\n")

def crop(path, out, box):
    im = Image.open(path).convert('RGB')
    im.crop(box).save(out)

base = r'E:\MiaoR\Documents\Projects\AndroidStudioProjects\EarlyBirdDorm'
sample(base + r'\fix_dorm.png', base + r'\dorm_grid.txt')
sample(base + r'\fix_editor.png', base + r'\editor_grid.txt')

# crops for closer look
# dorm: "加入宿舍" card with invite code input - likely middle/lower area
crop(base + r'\fix_dorm.png', base + r'\dorm_top.png', (0, 0, 1080, 800))
crop(base + r'\fix_dorm.png', base + r'\dorm_mid.png', (0, 600, 1080, 1600))
crop(base + r'\fix_dorm.png', base + r'\dorm_bot.png', (0, 1400, 1080, 2400))
# editor: top title area and bottom buttons
crop(base + r'\fix_editor.png', base + r'\editor_top.png', (0, 0, 1080, 600))
crop(base + r'\fix_editor.png', base + r'\editor_bot.png', (0, 1800, 1080, 2400))
crop(base + r'\fix_editor.png', base + r'\editor_mid.png', (0, 600, 1080, 1800))
print('done')
