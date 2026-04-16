import os
import random
import time
import logging
from selenium import webdriver
from selenium.webdriver.chrome.service import Service
from selenium.webdriver.common.by import By
from selenium.webdriver.support.ui import WebDriverWait
from selenium.webdriver.support import expected_conditions as EC
from webdriver_manager.chrome import ChromeDriverManager
from webdriver_manager.firefox import GeckoDriverManager

logging.basicConfig(level=logging.INFO)

# Function to select a random file from a directory with a specific extension
def get_random_file(directory, extension):
    files = [f for f in os.listdir(directory) if f.endswith(extension)]
    return os.path.join(directory, random.choice(files)) if files else None

# Paths to input directories (repo root is two levels above this directory: cnv/regression-analysis -> repo)
_REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
_INPUTS = os.path.join(_REPO_ROOT, "inputs-examples")
scene_file_directory = os.path.join(_INPUTS, "scene-input-files")
texmap_file_directory = os.path.join(_INPUTS, "texture-input-files")
image_file_directory = os.path.join(_INPUTS, "image-input-files")

# Initialize WebDriver
service = Service(GeckoDriverManager().install())
driver = webdriver.Firefox(service=service)

try:
    # Open the URL
    driver.get("http://grupos.ist.utl.pt/~meic-cnv.daemon/project/")

    # Wait until the page is fully loaded
    wait = WebDriverWait(driver, 10)
    wait.until(EC.presence_of_element_located((By.ID, "targetAddress")))

    while True:
        address_field = driver.find_element(By.ID, "targetAddress")
        address_field.clear()
        address_field.send_keys("ec2-13-53-174-180.eu-north-1.compute.amazonaws.com")

        address_field = driver.find_element(By.ID, "targetPort")
        address_field.clear()
        address_field.send_keys("8080")
        
        # Select random scene file with .txt extension
        scene_file_path = get_random_file(scene_file_directory, ".txt")
        if scene_file_path:
            scene_file_input = driver.find_element(By.ID, "sceneFile")
            scene_file_input.send_keys(scene_file_path)
        
        # Select random texmap file with .jpeg extension
        texmap_file_path = get_random_file(texmap_file_directory, ".jpeg")
        if texmap_file_path:
            texmap_file_input = driver.find_element(By.ID, "texmapFile")
            texmap_file_input.send_keys(texmap_file_path)

        # Set random values for scene and window parameters
        def set_random_value(element_id):
            element = driver.find_element(By.ID, element_id)
            element.clear()
            element.send_keys(str(random.randint(100, 1000)))

        set_random_value("scols")
        set_random_value("srows")
        set_random_value("wcols")
        set_random_value("wrows")

        # Click the execute button for Ray Tracing
        execute_button_raytracer = driver.find_element(By.ID, "executeButton")
        execute_button_raytracer.click()

        # Wait for the execution to complete (adjust time as needed)
        time.sleep(30)

        # Select random image file with .jpg extension for Image Processing
        image_file_path = get_random_file(image_file_directory, ".jpg")
        if image_file_path:
            image_file_input = driver.find_element(By.XPATH, "//input[@type='file' and contains(@onchange, 'previewImageproc')]")
            image_file_input.send_keys(image_file_path)

            # Select a random operation (blur or enhance)
            operation = random.choice(["blurimage", "enhanceimage"])
            operation_select = driver.find_element(By.ID, "operation")
            for option in operation_select.find_elements(By.TAG_NAME, 'option'):
                if option.get_attribute("value") == operation:
                    option.click()
                    break

            # Click the execute button for Image Processing
            execute_button_imageproc = driver.find_element(By.XPATH, "//button[contains(@onclick, 'executeImageproc')]")
            execute_button_imageproc.click()

            # Wait for the execution to complete (adjust time as needed)
            time.sleep(30)

finally:
    # Close the driver
    logging.info("Closing the driver")
    driver.quit()
