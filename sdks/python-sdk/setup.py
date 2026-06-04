from setuptools import setup, find_packages

setup(
    name="txcoordinator",
    version="1.0.0",
    description="分布式事务协调器Python SDK",
    author="Tx Coordinator Team",
    packages=find_packages(),
    install_requires=[
        "requests>=2.28.0",
    ],
    python_requires=">=3.7",
)
